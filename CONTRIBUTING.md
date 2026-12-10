# Contributing to PlayFetch

Thanks for considering contributing to **PlayFetch**!

## Development Setup
1. Clone the repository and open it in Android Studio (Ladybug or newer) or use CLI with JDK 17 + Android SDK 35.
2. Run tests before making changes:
   ```bash
   ./gradlew testDebugUnitTest
   ```

## Branch & Commit Conventions
- `main` holds buildable, CI-verified code.
- Create feature branches (`feat/your-feature` or `fix/your-fix`) from `main`.
- Use [Conventional Commits](https://www.conventionalcommits.org/) (`feat:`, `fix:`, `docs:`, `test:`, `chore:`, `ci:`).

## Pull Requests
- Include unit tests for any changes under `domain/engine/`.
- Ensure `./gradlew testDebugUnitTest lintDebug assembleDebug` passes locally before opening a PR.
