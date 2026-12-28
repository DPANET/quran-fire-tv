# Releasing the Fire TV app

| File | What it is |
|---|---|
| `listing/en_US/` | The store texts, each to be pasted into the field of the same name |
| `listing/images/` | The store pictures, drawn by `draw-images.js` |
| `screenshots.py` | Takes the store screenshots from a connected Fire TV |
| `upload.py` | Sends later versions to the store. `upload_test.py` tests it without Amazon |
| `PRIVACY.md` | The privacy policy that the store page links to |

## The signing key (once)

Every version has to be signed with the same key. Make it on your own computer, and keep the file and its password in two safe places. Never put either in this repository.

```bash
keytool -genkeypair -keystore quran-tv.p12 -storetype PKCS12 -alias release -keyalg RSA -keysize 4096 -validity 10000
```

In the repository's settings on GitHub, under "Secrets and variables", then "Actions", add:

| Secret | Value |
|---|---|
| `TV_KEYSTORE_BASE64` | The key file as text: `base64 < quran-tv.p12` prints it |
| `TV_KEYSTORE_PASSWORD` | Its password |

## Building a version

1. For every version after the first, raise `versionCode` and `versionName` under `madaniTv` in `app/build.gradle.kts`.
2. On GitHub, open Actions, choose "Fire TV release", and press "Run workflow". It runs the tests, builds and signs the app, checks the result, and offers the APK for download.
3. Install that APK on a Fire TV and try it. It is not the same as the debug version: unused code is taken out and names are shortened.

To build it on your own computer instead, set these four variables and run the last line:

```bash
export ORG_GRADLE_PROJECT_STORE_FILE=/full/path/to/quran-tv.p12
export ORG_GRADLE_PROJECT_STORE_PASSWORD=…
export ORG_GRADLE_PROJECT_KEY_ALIAS=release
export ORG_GRADLE_PROJECT_KEY_PASSWORD=…
./gradlew :app:assembleMadaniTvRelease -PdisableFirebase
```

## The first version

Amazon only takes it by hand, in the Developer Console:

- [ ] A developer account with a verified identity
- [ ] The final name: it is in `tv_app_name`, the app's banner, the pictures here, and the texts
- [ ] The signed APK, tried on a real Fire TV as well as a virtual one
- [ ] Devices: Fire TV only
- [ ] Texts from `listing/en_US/`, with `testing_instructions.txt` as the notes for the tester
- [ ] Pictures from `listing/images/`: icon 512, icon 114, Fire TV icon, Fire TV background
- [ ] 3 to 10 screenshots, for the Fire TV tab and for the other tab
- [ ] The address of `PRIVACY.md`, and "no" to the questions about collecting personal data
- [ ] Price: free. No ads, no in-app purchases
- [ ] The content rating questions

The application id, `com.qurantv.reader`, can't change after that.

## Later versions

In the Developer Console, make a security profile and attach it to the App Submission API, under "API Access". Then add three more secrets on GitHub: `AMAZON_APP_ID`, `AMAZON_CLIENT_ID` and `AMAZON_CLIENT_SECRET`. Running the workflow with "Send to Amazon as a draft" then uploads the version. Nothing goes to Amazon's review until you submit the draft in the Console.
