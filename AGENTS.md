# Project rules

- Run every build, test and lint check on GitHub Actions only. Never run them locally.
- Keep code small and readable; follow SOLID and remove unused code and speculative abstractions.
- Reuse the Gradle Actions cache across runs. Keep the development signing key stable in GitHub Secrets; never commit signing material.
- Support installation on Android 8+. Bluetooth HID Device requires Android 9+; show the limitation on Android 8. Prioritize Android hosts.
- Validate protocol logic in CI and report physical Bluetooth compatibility as unverified until tested on devices.
