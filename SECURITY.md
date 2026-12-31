# Security Policy

## Supported versions

Security fixes are applied to the latest release of AxolotlPvP. Please reproduce
issues on the newest version before reporting.

## Reporting a vulnerability

**Do not open a public issue for security problems.**

Report privately by either:

- Using GitHub's [private vulnerability reporting](https://docs.github.com/en/code-security/security-advisories/guidance-on-reporting-and-writing-information-about-vulnerabilities/privately-reporting-a-security-vulnerability)
  (Security tab → "Report a vulnerability"), or
- Emailing the repository owner listed on the
  [GitHub profile](https://github.com/DevPratham404).

Please include:

- A description of the issue and its impact
- Steps to reproduce or a proof of concept
- Affected version(s) and server software
- Any suggested fix, if you have one

## What to expect

- Acknowledgement as soon as reasonably possible.
- An assessment and, where warranted, a fix in a future release.
- Credit for the report if you would like it, once a fix is available.

## Scope

This policy covers the AxolotlPvP plugin source and release binaries. It does not
cover third-party dependencies (Paper, Citizens, Vault, WorldEdit, PlaceholderAPI,
databases, or hosting providers) — report those to their respective projects.

## A note on secrets

Never commit real database passwords, API keys, or tokens. `config.yml` ships
with placeholder values only; keep your production secrets out of forks and
pull requests.
