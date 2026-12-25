# dView

A small Android app for **viewing only a handful of websites (up to 5)**, without a whole web
browser on the phone. Pick the few sites you need, like your local transit timetable or the
weather, and dView shows just those. Everything else on the web stays out of reach, which
helps cut down on screen time.

Made for **GrapheneOS** (works on Android 11+). Current version: **1.2.1**.

For desktop Linux there is a sibling project, [dFox](https://github.com/Doggydoggywhatnow/dFox):
the same idea with up to 10 sites, built on Waterfox.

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

## Opening links from other apps

dView can be your phone's **default app for links**, so a link in a message or another app still
opens, without a full browser and its endless searching.

- Turn it on with **⋮ → Make dView the default for links** (or Settings → Apps → Default apps →
  Browser app → dView). You can also **Share** a link to *Open in dView*.
- A link opens on its own screen with **no address bar and no search**. Links you tap stay on that
  link's site (and your saved sites); pages the site sends you to by itself work, as for saved sites.
  Back, or ✕, returns you to the app you came from.
- A link to one of your saved sites opens with that site's name, logo and extra domains.
- Only `https` web links open (`http` is upgraded). Local network addresses, files and app links don't.
- Don't want this? **⋮ → Open links from other apps** switches it off, and dView is a plain app again.

## GrapheneOS and dBrowse

dView renders pages with Android's **system WebView**, which on GrapheneOS is **Vanadium's WebView**
(`app.vanadium.webview`), built into the OS. It does **not** use the Vanadium browser app and bundles
no browser engine of its own. That fits with
[dBrowse](https://github.com/Doggydoggywhatnow/dBrowse):

- You can remove or disable the **Vanadium browser** (`app.vanadium.browser`) with dBrowse and
  dView keeps working, because it only needs the WebView. dBrowse never removes or disables the
  active WebView provider.
- While link opening is on, dView counts as a browser, so **dBrowse lists it** in its browser list.
  Leave it there (don't remove it) if you want links to keep opening. Switching link opening off
  (⋮ menu) takes dView off dBrowse's list.

## Privacy

- Permissions: `INTERNET` (to load your sites and opened links) and location (only used if you allow a site).
- No analytics, ads, accounts or tracking. The WebView's metrics reporting is turned off.
- Third-party cookies are blocked, and mixed (http-in-https) content is never loaded.
- Your saved sites and logos live in app-private storage, excluded from all backups and device
  transfers (`allowBackup=false`).

## Install

Download `dView.apk` from the [`apk/`](apk/) folder (or the **dView-apk** artifact of the latest
[Build](../../actions) run) and open it on your phone. Allow installing from that app when Android
asks.

Newer versions install over older ones and keep your saved sites, as long as both are signed with
the same key.

> The APK in `apk/` is signed with a debug key. If you later install a build signed with a
> different key (for example your own release key), uninstall the old one first. Your saved sites
> are not kept when you do that.
>
> **Updating from 1.2.0 or older:** the 1.2.1 APK is signed with a different debug key, so uninstall
> the old dView first and add your sites again.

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
refused, extra domains, pages a site sends you to), incoming links and shared text, logo and name
parsing, site storage, and headless Robolectric tests of the home screen and the link screen.
Pages themselves can only be checked on a real device or emulator.

## Versions

- **1.2.1**: fixes maps and other content sized to the screen height not showing, such as the bus
  route maps on hta.org.
- **1.2.0**: open links from other apps and from **Share**; can be the default app for links;
  links to saved sites open with that site's settings; link opening can be switched off.
- **1.1.0**: pages a site sends you to by itself (sign-in, payment) are allowed for the visit;
  per-site **extra domains**, with recently blocked addresses offered in one tap.
- **1.0.0**: home screen of up to 5 sites with their logos; add, edit, reorder and remove sites;
  pages limited to your saved sites; location prompts; sign out of all sites.

## License

Public domain (see `LICENSE`).
