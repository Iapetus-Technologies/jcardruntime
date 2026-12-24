# SPDX-FileCopyrightText: 2026 JCardRuntime contributors
# SPDX-License-Identifier: Apache-2.0
"""Exercise release decisions without publishing or calling GitHub."""
import json
import os
from pathlib import Path
import tempfile
import unittest
from unittest.mock import patch

import release


class ReleaseTests(unittest.TestCase):
    def setUp(self):
        tmp = tempfile.TemporaryDirectory()
        self.addCleanup(tmp.cleanup)
        self.addCleanup(os.chdir, Path.cwd())
        os.chdir(tmp.name)
        self.sha = "1" * 40
        self.old = "2" * 40
        self.main = self.sha
        self.existing = []
        self.writes = []
        self.downloads = []
        self.ref = "refs/heads/main"
        self.assets = ["jcardruntime.jar", "SHA256SUMS"]
        for name in self.assets:
            Path(name).write_bytes(b"verified")

    def command(self, *args):
        if args[:2] == ("git", "rev-parse"):
            return self.old if "tags/development" in args[-1] else self.sha
        if args[:2] == ("git", "tag"):
            return ""
        if args[:3] == ("gh", "api", "--paginate"):
            return json.dumps([self.existing])
        if args[:2] == ("gh", "api") and args[2].endswith("/commits/main"):
            return self.main
        if args[:3] == ("gh", "release", "download"):
            self.downloads.append(args[3])
            for name in self.assets:
                (Path(args[-1]) / name).write_bytes(Path(name).read_bytes())
            return ""
        self.writes.append(args)
        return ""

    def publish(self, event="push", ancestor=True):
        env = dict(GITHUB_EVENT_NAME=event, GITHUB_REF=self.ref,
                   GITHUB_REPOSITORY="example/project", GITHUB_SHA=self.sha)
        with patch("builtins.print"), patch.dict(os.environ, env), patch.object(release, "run", self.command), \
                patch.object(release, "ancestor", return_value=ancestor), \
                patch.object(release, "prepare", return_value=self.assets):
            release.publish()

    def test_first_prerelease(self):
        self.publish()
        self.assertEqual(self.downloads, ["development"])
        self.assertEqual(len(self.writes), 1)
        self.assertEqual(self.writes[0][:4], ("gh", "release", "create", "development"))
        for flag in ("--prerelease", "--latest=false", self.sha, *self.assets):
            self.assertIn(flag, self.writes[0])

    def test_download_rejects_incomplete_or_different_assets(self):
        def altered(*args):
            self.command(*args)
            (Path(args[-1]) / "jcardruntime.jar").write_bytes(b"changed")

        for fake in (altered, lambda *args: None):
            with patch.object(release, "run", fake), self.assertRaises(SystemExit):
                release.verify_download("development", self.assets)

    def test_rolling_update(self):
        self.existing = [dict(tag_name="development", draft=False, prerelease=True)]
        self.publish()
        self.assertIn("force=false", self.writes[0])
        self.assertIn("jcardruntime.jar", self.writes[1])
        self.assertIn("SHA256SUMS", self.writes[2])
        self.assertEqual(self.writes[-1][2], "edit")
        self.writes.clear()
        with self.assertRaises(SystemExit):
            self.publish(ancestor=False)
        self.assertFalse(self.writes)

    def test_version_and_rerun(self):
        self.ref = "refs/tags/v0.1.0"
        self.publish()
        self.assertIn("--verify-tag", self.writes[0])
        self.assertNotIn("--prerelease", self.writes[0])
        self.writes.clear()
        self.existing = [dict(tag_name="v0.1.0", draft=False, prerelease=False)]
        self.publish()
        self.assertFalse(self.writes)

    def test_skip_or_reject_unsafe_inputs(self):
        self.main = self.old
        self.publish()
        for event in ("pull_request", "workflow_dispatch"):
            with self.assertRaises(SystemExit):
                self.publish(event)
        self.ref = "refs/tags/v1.0.0"
        with self.assertRaises(SystemExit):
            self.publish(ancestor=False)
        self.ref = "refs/tags/v1.0.0-rc1"
        with self.assertRaises(SystemExit):
            self.publish()
        self.assertFalse(self.writes)

    def test_tag_version_in_all_modules(self):
        paths = [Path(m) / "pom.xml" for m in
                 (".", "simulator", "tool", "maven-plugin", "scripts/consumer")]
        for pom in paths:
            pom.parent.mkdir(parents=True, exist_ok=True)
            pom.write_text("<project><version>0.1.0-SNAPSHOT</version></project>")
        release.set_version("v1.2.3")
        for pom in paths:
            self.assertIn("<version>1.2.3</version>", pom.read_text())


if __name__ == "__main__":
    unittest.main()
