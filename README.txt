Video Downloader HMAs  v2.8
Developed by Eng. Hussein Ali Saadoon - HMAs Software Company
===========================

العربي
------
1) فك الضغط عن المجلد.
2) على الكمبيوتر: شغّل  start_app.bat  (يفتح البرنامج بنافذة مستقلة مثل التطبيق، بدون متصفح ولا نافذة سوداء، وإذا سكّرت النافذة يتوقف).
   أو  start.bat  (نفس الشي لكن مع نافذة الـ CMD تبيّن الرسائل).
   يحتاج Microsoft Edge أو Chrome (موجود بويندوز 10/11). للمتصفح العادي أضف  --browser  للأمر.
3) على الموبايل نفس الواي فاي: شغّل  start_mobile.bat  وافتح رابط Phone.
4) على الموبايل من أي مكان (بيانات): شغّل  start_online.bat
   - اكتب كلمة سر (حروف وأرقام فقط).
   - يطلع رابط مثل  https://xxxx.trycloudflare.com  افتحه من الموبايل.
   - عند طلب تسجيل الدخول: اسم المستخدم أي شي، وكلمة السر اللي اخترتها.
   - خلّي النافذتين مفتوحتين، وسكّرهم لإيقاف المشاركة. الرابط يتغيّر كل مرة.
5) أندرويد بدون كمبيوتر (Termux): نزّل Termux من F-Droid، نفّذ termux-setup-storage ووافق، ثم  bash termux_setup.sh  من مجلد الملفات، وبعدها شغّل ~/vd وافتح http://localhost:8000
- الفيديوهات تنحفظ بمجلد:  Downloads\Videos
- ملف index.html هو واجهة الصفحة. لا تفتحه لحاله.
- إذا فشل موقع معين: شغّل أي ملف bat مرة ثانية حتى يتحدّث yt-dlp.
- انستغرام/فيسبوك: المحتوى الخاص أو اللي يطلب تسجيل دخول ما ينزل.
- لا تشارك رابط start_online مع أحد ما تثق بيه.

English
-------
1) Extract the folder.
2) PC: run  start_app.bat  (opens as a standalone app window, no browser and no black console; closing the window stops the program).
   Or  start.bat  (same, but with the CMD window showing messages).
   Needs Microsoft Edge or Chrome (included in Windows 10/11). Add  --browser  to use the normal browser.
3) Phone on same Wi-Fi: run  start_mobile.bat  and open the "Phone" link.
4) Phone from anywhere (mobile data): run  start_online.bat
   - Choose a password (letters and numbers only).
   - A link like  https://xxxx.trycloudflare.com  appears; open it on your phone.
   - When asked to sign in: any user name, and the password you chose.
   - Keep both windows open; close them to stop sharing. The link changes every time.
5) Android without a PC (Termux): install Termux from F-Droid, run termux-setup-storage and allow, then  bash termux_setup.sh  from this folder, then run ~/vd and open http://localhost:8000
- Files are saved to:  Downloads\Videos
- index.html is the page UI. Do not open it alone.
- If a site fails, run any bat file again to update yt-dlp.
- Instagram/Facebook: private or login-only content cannot be downloaded.
- Do not share your online link with people you don't trust.

For personal use only. Respect content creators' rights.
