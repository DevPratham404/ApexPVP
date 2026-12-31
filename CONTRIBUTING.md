# Contributing to AxolotlPvP

Thanks for helping improve AxolotlPvP! This guide keeps contributions smooth and
reviewable.

## Before you start

- Read [`LICENSE`](LICENSE). The project is **source-available**, not MIT:
  running it on your own server and submitting pull requests is allowed, but
  redistributing or rebranding it is not.
- Search existing [issues](https://github.com/DevPratham404/AxolotlPvP/issues)
  before opening a new one.
- For security problems, follow [`SECURITY.md`](SECURITY.md) instead of opening
  a public issue.

## Reporting bugs

Open an issue with:

- Plugin version and build (for example `1.0.0`)
- Server software and version (for example Paper `26.3`)
- Java version (`java -version`)
- Relevant `latest.log` / console output, ideally as a paste or code block
- Clear reproduction steps and expected vs. actual behavior

## Suggesting features

Describe the problem you want to solve, not just the implementation you have in
mind. Screenshots or short clips help for UI and gameplay changes.

## Submitting a pull request

1. Fork the repository and create a focused branch, e.g.
   `fix/arena-rollback` or `feature/kit-presets`.
2. Keep each PR limited to one topic; avoid unrelated formatting churn.
3. Match the existing code style and package layout (`com.axolotlpvp.*`).
4. Add or update tests where practical.
5. Build and test locally:

   ```bash
   ./gradlew clean test shadowJar :axolotl-velocity:shadowJar
   ```

6. In the PR description, explain:
   - What changed and why
   - How you tested it (server version, steps)
   - Any breaking changes or config migrations

## Contribution licensing

By submitting a pull request, patch, or other contribution, you grant
DevPratham404 a perpetual, worldwide, non-exclusive, royalty-free, irrevocable
license to use, reproduce, modify, distribute, sublicense, and relicense your
contribution as part of AxolotlPvP, as described in [`LICENSE`](LICENSE). Only
submit work you have the right to license.
