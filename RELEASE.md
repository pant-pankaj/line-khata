# Release
1. In AdMob add the app and a Banner ad unit. In GitHub > Settings > Secrets and variables > Actions > Variables add ADMOB_APP_ID and ADMOB_BANNER_ID.
2. Create an upload keystore on your own computer and keep it and its password safe:
   `keytool -genkeypair -keystore upload.jks -alias upload -keyalg RSA -keysize 2048 -validity 10000`
3. Add secrets SIGNING_KEYSTORE_BASE64, SIGNING_STORE_PASSWORD, SIGNING_KEY_ALIAS, SIGNING_KEY_PASSWORD.
4. Run Actions > Release AAB and download the .aab.
5. Play Console: create the app, upload to closed testing, fill Data safety, Ads (yes), content rating, and give a public privacy policy URL (publish PRIVACY_POLICY.md on a public page after adding your contact email).
6. In AdMob set up the consent message (Privacy & messaging) and publish app-ads.txt on your developer website.
