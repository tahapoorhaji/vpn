# محدودیت‌های شناخته‌شده و شفاف (KNOWN_LIMITATIONS.md)

1. **وضعیت اجرای تست و بیلد محلی:**
   - سیستم محلی ویندوز دارای **۶ گیگابایت رم کل** است و `VirtualizationFirmwareEnabled = False` می‌باشد؛ بنابراین هیچ بیلد سنگین Gradle/NDK/Go یا Android Emulator به‌صورت محلی اجرا نمی‌شود. تمامی بیلدها، تست‌های واحد، Roborazzi، Emulator KVM و بسته‌بندی APK/AAB باید روی **GitHub Actions (`ubuntu-latest`)** اجرا شوند.
   - وضعیت **دستگاه فیزیکی (Physical Device):** `Unverified` (هیچ APK روی گوشی فیزیکی نصب یا تست نشده است).

2. **حساب کاربری Arman VPN (وابستگی خارجی کاربر):**
   - Arman VPN (`armanlife/arman-vpn-client`) یک کلاینت غیررسمی متن‌باز است که ترافیک HTTP/1.1، H2 و H3 را از طریق CDN موزیلا/Fastly با حساب موزیلای کاربر (سهمیه ۵۰ گیگابایت ماهانه، پورت‌های محدود TCP `80,443,8080,8443` و UDP `80,443,3478,8080,8443,49152-65534`) مسیریابی می‌کند و از **Mozilla VPN پولی** و **پروکسی مرورگر فایرفاکس** کاملاً مجزاست.
   - هیچ حساب کاربری یا توکن جعلی در پروژه قرار ندارد؛ بنابراین آزمون زنده end-to-end با حساب واقعی موزیلا نیازمند واردکردن توکن معتبر توسط خود کاربر در صفحه **Arman VPN Account** است.

3. **موتورهای فرآیند فرزند ایزوله (`libxray_bin.so` و `libarman_bin.so`):**
   - برای اجرای بدون خطای `ProcessBuilder` از `applicationInfo.nativeLibraryDir` روی همه نسخه‌های اندروید، گزینه `packaging.jniLibs.useLegacyPackaging = true` و `android:extractNativeLibs="true"` فعال شده است. هر دو باینری همچنین با `-Wl,-z,max-page-size=16384` ساخته و در CI با `llvm-readelf -l` کنترل می‌شوند.
   - آرگومان‌های CLI دقیق `arman-vpn-core` در اولین اجرای CI بررسی می‌شوند و در صورت تفاوت پرچم‌های خط فرمان در نسخه `v1.0.24`، آداپتور `ArmanVpnEngine.kt` دقیقاً با آن همگام می‌گردد.

4. **مقایسه و انتخاب نهایی مجوز (Neutral License Audit):**
   - انتخاب نهایی مجوز انتشار با کاربر است؛ در CI فایل `LICENSE_AUDIT_REPORT.md` / `aboutlibraries.json` و `engine_licenses_audit.txt` به‌صورت خودکار تولید می‌شوند تا تمامی وابستگی‌های `GPL-3.0`, `AGPL-3.0`, `MPL-2.0`, `LGPL-3.0`, `Apache-2.0`, `MIT`, `BSD`, `OFL-1.1` به‌صورت شفاف مستند باشند.
