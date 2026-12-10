# dView

A small Android app for **viewing only a handful of websites (up to 5)**, without a whole web
browser on the phone. Pick the few sites you need, like your local transit timetable or the
weather, and dView shows just those. Everything else on the web stays out of reach, which
helps cut down on screen time.

Made for **GrapheneOS** (works on Android 11+).

## How it works

- The home screen shows your sites as **rounded-square tiles with each site's logo**, in the
  middle of the screen. Tap one to open it.
- Tap **Add site**, type an address (`metrotransit.org`) and optionally a name. dView looks up
  the site's name and logo by itself (web-app manifest icons, apple-touch-icon, or favicon). If it
  can't find a logo, it uses a coloured tile with the site's first letter.
- **Long-press** a tile to rename it, change its address, move it, get its logo again, allow extra
  domains, or remove it.
- Works over **Wi-Fi or mobile data**. Plain `http` is always upgraded to `https`.

### Only your sites open

- **Links you tap** can only go to your saved sites (and their subdomains, so `www.` and `maps.`
  of the same site work) and to the site's **extra domains**. Any other address is refused with a
  short message. It is **never** handed to a browser.
- **Pages the site sends you to by itself** (redirects, forms it submits, scripts that move you on
  without a tap) are allowed, for example a sign-in or payment page on another domain. That domain
  then stays allowed until you go back to the home screen. While you are on another domain its
  address is shown under the site's name.
- **Extra domains:** long-press a site → *Also allow* to let it open other addresses it needs, like
  `login.bankprovider.com` (subdomains included). Addresses that were just blocked on that site are
  offered there with one tap.
- Images, maps, videos and other content that a page embeds from other domains always load.
- Phone numbers, email addresses and map locations (`tel:`, `mailto:`, `sms:`, `geo:`) open in
  your phone, mail, messages or maps app.
- No downloads, no file uploads, no camera or microphone, no pop-up windows.
- A site may ask for your **location** (for example "stops near me"). dView asks you first, then
  Android asks for the permission. **⋮ → Sign out of all sites** removes cookies, site data and
  location permissions.

## GrapheneOS and dBrowse

dView renders pages with Android's **system WebView**. On GrapheneOS that is **Vanadium's WebView**
(`app.vanadium.webview`), not the Vanadium browser app. So dView fits with
[dBrowse](https://github.com/Doggydoggywhatnow/dBrowse):

- You can remove or disable the **Vanadium browser** (`app.vanadium.browser`) with dBrowse and
  dView keeps working, because it only needs the WebView. dBrowse never removes the WebView.
- dView declares **no http/https link handler**, so it is not a browser: dBrowse does not list it,
  and Android never offers it for opening links from other apps. CI checks this on every build.

## Privacy

- Permissions: `INTERNET` (to load your sites) and location (only used if you allow a site).
- No analytics, ads, accounts or tracking. The WebView's metrics reporting is turned off.
- Third-party cookies are blocked, and mixed (http-in-https) content is never loaded.
- Your saved sites and logos live in app-private storage, excluded from all backups and device
  transfers (`allowBackup=false`).

## Install

Download `dView.apk` from the [`apk/`](apk/) folder (or the **dView-apk** artifact of the latest
[Build](../../actions) run) and open it on your phone. Allow installing from that app when Android
asks.

> The APK in `apk/` is signed with a debug key. If you later install a build signed with a
> different key (for example your own release key), uninstall the old one first. Your saved sites
> are not kept when you do that.

## Building

Requires JDK 17+ and the Android SDK (platform 36).

```bash
./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease
```

The APK is written to `app/build/outputs/apk/release/app-release.apk`.

### Signing

Without a keystore the release APK is signed with the debug key. To sign with your own key:

```bash
keytool -genkeypair -keystore dview-release.jks -alias dview -keyalg RSA -keysize 4096 -validity 10000
cp keystore.properties.example keystore.properties   # then fill in the values
```

`keystore.properties` and `*.jks` are git-ignored. CI can use the environment variables
`DVIEW_KEYSTORE_FILE`, `DVIEW_KEYSTORE_PASSWORD`, `DVIEW_KEY_ALIAS` and `DVIEW_KEY_PASSWORD`
(and the repository secret `DVIEW_KEYSTORE_BASE64`). Keep the same key for every release so updates
install over the previous version.

### Tests

`./gradlew :app:testDebugUnitTest` runs unit tests for the address rules (what may open, what is
refused), logo and name parsing, site storage, and a headless Robolectric test of the home screen.
Pages themselves can only be checked on a real device or emulator.

## License

Public domain (see `LICENSE`).
