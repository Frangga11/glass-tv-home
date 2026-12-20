# Releasing Dempo Home

Test builds from CI are signed with a throwaway test key kept between CI runs. A public release is signed with
the **owner's release key**: the key that every future update must also be signed with, for as long as the app
exists. Android only installs an update over an app signed with the same key.

The release key is made by the owner, on the owner's own device. It never goes into the repository, a log or a
chat, and neither do its passwords. The repository only holds the instructions (this file), the build settings
that read the key from the environment (`launcher/app/build.gradle`) and the workflow that uses it
(`.github/workflows/release-signed.yml`).

## 1. Make the key (once, on your own device)

On an Android phone, use **Termux** from F-Droid (the Play Store build is out of date). On a computer, any
terminal with JDK 17 works the same way.

```sh
pkg update
pkg install openjdk-17 gh
keytool -genkeypair -v -keystore dempo-release.p12 -storetype PKCS12 \
  -alias dempo -keyalg RSA -keysize 4096 -validity 10950 \
  -dname "CN=Frangga11, O=Dempo Home, C=ID"
```

`keytool` asks for a password twice. Choose a long one and keep it in a password manager. In a PKCS12 file the
key password is the same as the file's password.

Write down the certificate fingerprint; it is public and lets anyone check that an APK is really yours:

```sh
keytool -list -v -keystore dempo-release.p12 | grep SHA256
```

## 2. Keep two copies, then give it to GitHub

1. **Back it up before anything else.** Copy `dempo-release.p12` to two places only you can reach (for example a
   USB stick and a private cloud folder), and keep the password apart from the file. If the key or its password
   is lost, no update can ever install over the released app again.
2. Sign in to GitHub from Termux: `gh auth login`.
3. Store the key and its details as **Actions secrets** of the repository. Each `gh secret set` without a value
   asks for it, hidden:

```sh
base64 -w0 dempo-release.p12 | gh secret set DEMPO_RELEASE_KEYSTORE_BASE64 -R Frangga11/glass-tv-home
gh secret set DEMPO_RELEASE_STORE_PASSWORD -R Frangga11/glass-tv-home
gh secret set DEMPO_RELEASE_KEY_PASSWORD -R Frangga11/glass-tv-home
gh secret set DEMPO_RELEASE_KEY_ALIAS -R Frangga11/glass-tv-home --body dempo
```

The two passwords are the same password. Check: `gh secret list -R Frangga11/glass-tv-home` shows the four
names (never their values).

## 3. Publish a release

Pushing a version tag (`v0.5.0`, `v0.6.0`, ...) runs **Signed release APK**. It runs the unit tests, builds,
signs with the release key, refuses an APK signed with the test key, and attaches `Dempo-Home-<version>.apk`
(and its SHA-256) to a GitHub Release, as a direct `.apk` download. Raise `versionCode` and `versionName` in
`launcher/app/build.gradle` before each release.

## One test key for every branch

CI used to keep its test key in the Actions cache. A cache made on one pull request's branch is not shared with
the branches beside it, so each branch made its own key, and a test APK from one branch refused to install over
one from another ("signatures do not match"). Seen on 2026-12-20: three branches, three different test keys.

Give CI one test key as a secret, made once in Termux (a throwaway key, not the release key; its password is
`android` because the build expects that):

```sh
keytool -genkeypair -keystore dempo-test.keystore -storetype PKCS12 -storepass android -keypass android \
  -alias androiddebugkey -dname "CN=Android Debug,O=Android,C=US" -keyalg RSA -keysize 2048 -validity 10950
base64 -w0 dempo-test.keystore | gh secret set DEMPO_TEST_KEYSTORE_BASE64 -R Frangga11/glass-tv-home
```

From then on every test APK, from any branch, installs over the last. TVs that already have a test build need
one last uninstall to move to this key (see below).

## Moving a TV from a test build to the release

A TV with a test build installed cannot update to the release: the keys differ. Dempo Home has to be uninstalled
once (its settings, profiles and pictures on that TV go with it) and the release installed. Before uninstalling,
make sure the TV still has another home screen enabled, or the Home button has nowhere to go: re-enable the
stock launcher first (`pm enable <its package>`), and disable it again once the release is set as Home.
