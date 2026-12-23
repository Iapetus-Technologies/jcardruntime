# Contributing to JCardRuntime

Submit original work that you have permission to contribute. Unless explicitly
stated otherwise, contributions intentionally submitted for inclusion are under
the [Apache License 2.0](LICENSE), section 5. Identify any third-party content
and its source and terms before submitting it.

- Give new source files an SPDX copyright line identifying the actual owner
  and the SPDX license identifier `Apache-2.0`. Use [REUSE.toml](REUSE.toml)
  for files that cannot carry headers.
- Preserve existing copyright, attribution, trademark and license notices.
  Add a prominent modification notice when changing an inherited file, for
  example `Modified by JCardRuntime contributors in 2026.` Use the applicable year.
- Review both the source and packaged contents of new dependencies. Update
  [third-party notices](THIRD-PARTY-NOTICES.md), [NOTICE](NOTICE), license
  copies and the dependency inventory together. Document any unresolved rights.
- Include a regression test for changed behavior. Update [CHANGELOG.md](CHANGELOG.md)
  and the [tool integration guide](notes/Tool-Integration.md) when public launch or diagnostic interfaces change.
- Run `make reuse` with REUSE installed and follow the [packaged verification
  instructions](README.md#verify-the-packaged-simulator). Keep SDK archives,
  generated binaries and local card data out of commits.

## Working in a public repository

Treat every pushed branch, tag, commit message and pull request as public.
Start work from `main` and keep private planning, proprietary integration
details and repository backups outside this checkout. When bringing in
upstream changes, review the patch and preserve attribution. Merging unrelated
history can publish older files even when the current tree is clean.

Before committing, check `git var GIT_AUTHOR_IDENT` and `git var GIT_COMMITTER_IDENT`
locally. Choose a public identity and an email address suitable for publication.
To avoid publishing a local time-zone offset on a new commit, run
`TZ=UTC git commit` in a POSIX shell. Review `git log --format=fuller` before
pushing. Check the repository history itself when creating the first remote.
Git hooks and local identity settings need separate setup in each checkout.

## Keeping credentials out of Git

Use synthetic card data and public test vectors. Store personal profiles under
`profiles/local/` and keep Maven credentials in your user settings. Inspect
APDU traces, crash dumps and build logs before sharing them. Use trusted
development applets only. They run inside the host JVM.

Install [Gitleaks](https://github.com/gitleaks/gitleaks/releases/tag/v8.28.0)
on your PATH. CI uses version 8.28.0. Review `git diff --cached` locally,
then run these checks from a full Git clone.

```sh
bash scripts/check-secrets.sh --index
bash scripts/check-secrets.sh
```

The first command checks the staged snapshot and rejects tracked paths covered
by the repository ignore rules. The second also checks that the current branch descends solely from the
public source snapshot and scans local Git history and commit messages. You can run them from pre-commit and pre-push hooks respectively.
The two exceptions in the scanner configuration cover exact inherited cipher
test vectors at their known test paths. Review any new finding individually.

Before publishing, review author email addresses, historical binaries and
[distribution rights](THIRD-PARTY-NOTICES.md#before-external-distribution).
Enable [GitHub push protection](https://docs.github.com/en/code-security/concepts/secret-security/push-protection)
where available. CI runs after upload. A clean scan cannot establish that all
data is safe to share. If a credential was exposed, revoke or rotate it
immediately and coordinate cleanup of affected commits and copies.
