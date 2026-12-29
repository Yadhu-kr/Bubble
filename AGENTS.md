---
description: Auto-commit and push verified Bubble changes to GitHub
---

# Bubble Workspace Git Rule

- After completing and verifying any code or resource change in this repository (build and unit tests pass), automatically stage, commit with a concise message, and push to `origin main` without waiting for separate user confirmation.
- Before staging and pushing, verify via `git status` and a secret scan that no API keys (`AIza...`, `gsk_...`), `local.properties`, keystores, or build artifacts are included.
- If the build/tests fail or `git push` encounters an authentication or non-fast-forward conflict, stop and report the error instead of force-pushing.
