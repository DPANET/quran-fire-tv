# Releasing the TV app

One app goes to both stores: Amazon takes an APK, and Google Play takes a bundle (AAB). Both come out of the same build.

| File | What it is |
|---|---|
| `listing/en_US/` | The texts for Amazon, each to be pasted into the field of the same name |
| `listing/images/` | The pictures for Amazon, drawn by `draw-images.js` |
| `google-play/` | The texts and pictures for Google Play |
| `check-apk.sh`, `check-bundle.sh` | Check what the stores would turn down |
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
2. On GitHub, open Actions, choose "TV release", and press "Run workflow". It runs the key TV tests, builds and signs the app, checks the result, and offers two downloads: `quran-tv` for Amazon and `quran-tv-google-play` for Google Play. Tick "Run every test" before a version goes to the public store, and after taking in an update of the original app: it adds Arabic, the older Fire OS, and the code that both apps share.
3. Install that APK on a Fire TV and try it. It is not the same as the debug version: unused code is taken out and names are shortened.

To build it on your own computer instead, set these four variables and run the last line:

```bash
export ORG_GRADLE_PROJECT_STORE_FILE=/full/path/to/quran-tv.p12
export ORG_GRADLE_PROJECT_STORE_PASSWORD=…
export ORG_GRADLE_PROJECT_KEY_ALIAS=release
export ORG_GRADLE_PROJECT_KEY_PASSWORD=…
./gradlew :app:assembleMadaniTvRelease :app:bundleMadaniTvRelease -PdisableFirebase
```

## The pilot on Amazon

[Live App Testing](https://developer.amazon.com/docs/app-testing/live-app-testing-getting-started) gives the app to people you choose before it is public. It is free, and asks for less than the store page does.

1. In the Developer Console, under "Tools & Services", then "Tester Management", add a group and its testers: the email address of each one's Amazon account, and their name. Add yourself too.
2. Under "My Apps", choose "Add new app" and save it. Open "Live App Testing" in its side menu, then "Create new parallel test".
3. Upload the signed APK from "Building a version", and choose Fire TV devices only. Leave out the ones with Vega OS.
4. Fill in the title from `title.txt`, the category, the language, the content rating and the export question. Add `icon-512x512.png` and `firetv-icon-1280x720.png`. The price is free.
5. Choose the group of testers and press "Submit Test".

Testers get an email with a link. On a Fire TV with Fire OS 7 or later they can also install "Appstore Beta Hub", which lists the app. Amazon passes on no feedback, so tell them where to send theirs.

For a corrected version, raise `versionCode`, build again, and choose "Add upcoming version" on the same test. When all is well, "Promote to upcoming" moves the app and its texts to the store page, where the rest of the list below is filled in.

## The first version on Amazon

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

## Later versions on Amazon

In the Developer Console, make a security profile and attach it to the App Submission API, under "API Access". Then add three more secrets on GitHub: `AMAZON_APP_ID`, `AMAZON_CLIENT_ID` and `AMAZON_CLIENT_SECRET`. Running the workflow with "Send to Amazon as a draft" then uploads the version. Nothing goes to Amazon's review until you submit the draft in the Console.

## Google Play

- [ ] A [developer account](https://play.google.com/console/signup) with a verified identity. A personal account must first [test with at least 12 people for 14 days](https://support.google.com/googleplay/android-developer/answer/14151465), and as the app is only for TVs, each of them needs one with Google TV or Android TV
- [ ] The app tried on a real Google TV
- [ ] A new app. Under "Test and release", "Advanced settings", "Form factors", add Android TV, choose its own release track, and opt in
- [ ] First an internal test, which takes up to 100 people and can start before the store page is finished
- [ ] The bundle from `quran-tv-google-play`. Google signs what people install, and knows from our key that an upload is ours
- [ ] Texts from `google-play/en_US/`, with `review_notes.txt` for the reviewer
- [ ] Pictures from `google-play/images/`: icon, feature graphic, TV banner, and the TV screenshots. The app's own tests drew those; ones taken on a TV with `screenshots.py` are better
- [ ] The address of `PRIVACY.md`, and a data safety form that says no data is collected or shared
- [ ] The two foreground services: media playback for the recitation, and data sync for downloads that the person starts
- [ ] No ads, free, and the questions about content rating and target age

The application id can't change after the first upload, and every upload needs a higher `versionCode`.
