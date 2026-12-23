// SPDX-FileCopyrightText: 2026 JCardRuntime contributors
// SPDX-License-Identifier: Apache-2.0
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;

import static java.nio.charset.StandardCharsets.UTF_8;

/** Runs with the build JDK. Notes and local history stay outside the JARs. */
class ReleaseNotes {
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        String artifact = args[1];
        String version = args[2];
        // Verified builds supply the source copy and the revision captured before the build.
        Path source = args.length == 4 ? Path.of(args[3]) : Path.of(".");
        List<String> revision = args.length == 4
                ? Files.readAllLines(output.resolve("revision.txt"))
                : revision();
        String head = revision.get(0);
        Path history = Path.of(".build-history", artifact + ".txt");
        var previous = Files.exists(history) ? Files.readAllLines(history) : List.<String>of();
        var changelog = Files.readAllLines(source.resolve("CHANGELOG.md"));
        var notes = new ArrayList<String>();
        notes.add("JCardRuntime " + version + " / " + artifact);
        notes.add("Built " + Instant.now().truncatedTo(ChronoUnit.SECONDS));
        notes.add("Revision " + head);
        if (revision.size() > 1) {
            notes.add("Includes uncommitted tracked changes");
            notes.addAll(revision.subList(1, revision.size()));
        }

        if (previous.isEmpty()) {
            notes.add("First local build for this target. Showing the latest changelog entry.");
            int start = 0;
            for (int i = 0; i < changelog.size(); i++) {
                if (changelog.get(i).startsWith("## ")) {
                    start = i;
                }
            }
            notes.add("");
            changelog.subList(start, changelog.size()).forEach(line -> notes.add(plain(line)));
        } else {
            String base = previous.get(0);
            notes.add("Previous package " + base);
            if (previous.get(1).equals("dirty")) {
                notes.add("The previous package included uncommitted changes.");
            }
            var oldLines = new HashSet<>(previous.subList(2, previous.size()));
            var additions = changelog.stream().filter(line -> !line.isBlank() && !oldLines.contains(line)).toList();
            if (!additions.isEmpty()) {
                notes.add("\nNew or updated changelog entries");
                additions.forEach(line -> notes.add(plain(line)));
            }
            notes.add("");
            if (!base.matches("[0-9a-f]{40,64}") || head.equals("unavailable")) {
                notes.add("Git comparison unavailable. See CHANGELOG.md for project history.");
            } else if (base.equals(head)) {
                notes.add("No new commits since the previous package.");
            } else {
                String commits = git("log", "--reverse", "--format=- %h %s", base + ".." + head, "--");
                notes.add(commits == null ? "Previous revision unavailable in this checkout."
                        : commits.isBlank() ? "No additional commits in this revision."
                        : "Project commits since the previous package\n" + commits);
            }
        }
        Files.createDirectories(output);
        Files.write(output.resolve("RELEASE-NOTES.txt"), notes);
        var snapshot = new ArrayList<>(List.of(head, revision.size() > 1 ? "dirty" : "clean"));
        snapshot.addAll(changelog);
        Files.createDirectories(history.getParent());
        Path tmp = Files.createTempFile(history.getParent(), artifact, ".tmp");
        Files.write(tmp, snapshot);
        Files.move(tmp, history, StandardCopyOption.REPLACE_EXISTING);
    }

    private static String plain(String line) {
        return line.replaceFirst("^#+ ", "").replaceAll("\\[([^]]+)]\\([^)]+\\)", "$1")
                .replace("`", "").replace("**", "");
    }

    private static List<String> revision() throws InterruptedException {
        String head = Files.exists(Path.of(".git")) ? git("rev-parse", "--verify", "HEAD") : null;
        if (head == null) {
            return List.of("unavailable");
        }
        var lines = new ArrayList<>(List.of(head));
        String status = git("status", "--porcelain", "--untracked-files=no");
        if (status != null) {
            status.lines().forEach(lines::add);
        }
        return lines;
    }

    private static String git(String... args) throws InterruptedException {
        var command = new ArrayList<>(List.of("git"));
        command.addAll(List.of(args));
        try {
            var process = new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.DISCARD).start();
            String result = new String(process.getInputStream().readAllBytes(), UTF_8);
            return process.waitFor() == 0 ? result.stripTrailing() : null;
        } catch (IOException missingGit) {
            return null;
        }
    }
}
