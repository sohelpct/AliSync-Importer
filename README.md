# AliSync Importer — Android Companion App (v2.0.0, build 19)

Browse **AliExpress** and **Amazon** right on your Android phone (switch stores anytime using the **AMZ / ALX** button in the top bar). Whenever you open a product page, the **Import Draft** button appears automatically. Tapping it captures gallery images, **variants & swatch prices** (Amazon automatically stays around 30 variants by dropping higher-priced colors/styles while preserving **all sizes**), full specifications, CDN-linked description images, and **external product gallery videos** (appended at the bottom of the draft description, then moved into **Extra Tabs -> Product Video** and removed from the description by AI), sends everything securely to **https://bloominggo.com**, saves it as a **WooCommerce Draft**, downloads gallery/variant images in chunks, and runs **Draft AI SEO v2.1.0**.

Build 19 adds **Amazon Auto-Import Robot** support:
- Paste, save, or auto-fill filtered **Amazon** search URLs (`amazon.com/s?k=...`) alongside **AliExpress**.
- Reads `bought in past month` sales badges, `out of 5 stars` ratings, prices, and ASINs directly from Amazon search cards.
- Checks both `_amazon_asin` / `_wcaz_asin` and `_aliexpress_item_id` in WooCommerce to skip already-imported duplicates before opening products.

Build 18 updates the **Auto-Import Robot** dialog:
- **Watchlist title** box right above the URL field (auto-suggested from AliExpress or Amazon search keywords).
- Single-line **Paste** (HTTPS AliExpress or Amazon links only) | **Save** (saves title, URL & filters directly to your WordPress watchlist to run later) | **Current Page** button row.

Build 17 added quick URL copy & auto-fill for mobile searches:
- **Copy URL icon** in the top bar copies the exact current HTTPS page address.
- **Bot auto-fill:** tapping **Bot** while viewing a filtered search page automatically fills that URL into the Robot box.

Build 16 added the **Auto-Import Robot (`Bot`)** for hands-free importing using your real browser session (synced with **Woo Product Mgr -> Auto Robot**):
- Load saved filtered search URLs from WordPress or paste any filtered URL directly on the phone.
- Filter by **minimum sold count** (e.g. `1000+` sold), **minimum rating**, **max drafts per run**, and **skip FREE promo / $0.00–$0.01 cards**.
- Bulk-checks `/wp-json/wcalx/v1/check-existing` to skip already-imported products *before* opening them.
- Keeps the screen awake during runs, paces requests naturally with a live countdown HUD, and auto-pauses cleanly if verification/CAPTCHA appears.

## 1. Update WordPress plugin first
Upload **woo-intermediate-product-manager-2.0.0.zip** in WordPress Admin -> Plugins -> Add New -> Upload Plugin, activate it, and deactivate the old standalone importer and BD Product Tabs plugins (all your data is preserved).

## 2. Create a WordPress Application Password
1. In WordPress Admin, open **Users -> Profile -> Application Passwords**.
2. Type `AliSync Mobile` and click **Add New Application Password**.
3. Copy the generated password (you will paste it inside the Android app settings).

## 3. Build the installable APK (2 easy options)

### Option A — No Android Studio needed (GitHub Actions, ~3 min)
1. Upload all files from this ZIP to your **private** GitHub repository (make sure `.github/workflows/build-apk.yml` is included).
2. Open the repository's **Actions** tab -> select **Build Android APK**.
3. Once it turns green, download **AliSync-Importer-APK** and install `app-debug.apk` on your Android phone (or let the in-app updater pull build 19 from Releases).

### Option B — Android Studio
1. Open this unzipped folder in Android Studio.
2. Wait for Gradle sync to finish, then click **Build -> Build Bundle(s) / APK(s) -> Build APK(s)**.
3. Transfer `app/build/outputs/apk/debug/app-debug.apk` to your phone and install it.

## 4. Connect the app to https://bloominggo.com
1. Open **AliSync Importer** on your phone and tap the **gear icon**.
2. Confirm Site URL is `https://bloominggo.com`, enter your WordPress username and Application Password, tap **Test connection**, then **Save**.
3. Browse AliExpress or tap **AMZ** in the top bar for Amazon, open any product, and tap **Import Draft**.

## Security Notes
- Uses **HTTPS only** (`usesCleartextTraffic="false"`).
- WordPress Application Password is stored encrypted using **Android Keystore (EncryptedSharedPreferences)**.
- No credentials or API keys are hardcoded in the app.
- Description images stay as CDN links by default to save WordPress hosting storage (controlled by plugin settings).
- The JavaScript capture bridge only runs after you explicitly tap **Import Draft** on an AliExpress or Amazon product page.
