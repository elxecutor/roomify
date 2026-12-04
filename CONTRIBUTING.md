# Contributing

Thanks for helping improve Roomify. Please follow the
[code of conduct](CODE_OF_CONDUCT.md).

## Before you start

- For a significant change, open an issue to discuss scope and trade-offs.
- Use dummy data. Never submit real matric numbers, device IDs, BLE addresses,
  location data, credentials, or unredacted diagnostic reports.
- Treat security and privacy concerns responsibly. Avoid posting sensitive
  details publicly; contact the repository owner privately through GitHub.

## Development

Use JDK 17, Android SDK API 35 and the Gradle wrapper. The current direct-BLE
pilot lives in `pilot/`; `app/` contains separate historical experiments and
`ios/` is an unverified prototype. Preserve direct-only behavior and the
student's Geist UI unless a change explicitly calls for something else.

Before opening a pull request, run:

```sh
./gradlew :pilot:testStudentDebugUnitTest :pilot:testLecturerDebugUnitTest \
  :pilot:assembleStudentDebug :pilot:assembleLecturerDebug --no-daemon
```

Add focused tests for behavior changes. Unit tests cannot establish radio
reliability: for BLE changes, report devices, Android versions, setup, results
and any hardware tests you could not run. Never infer theatre coverage from a
successful build or a small number of check-ins.

## Pull requests

1. Fork the repository and create a branch for your change.
2. Keep changes focused and explain the motivation and user-visible effects.
3. List the commands and device tests you ran, including failures or omissions.
4. Document protocol, permission, data-handling and compatibility changes.
5. Submit a pull request for review; do not include generated APKs or local SDK
   configuration.
