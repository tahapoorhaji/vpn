# گزارش پاک‌سازی جراحی محلی (CLEANUP_REPORT.md)

**تاریخ:** 2026-12-21  
**هدف:** آزادسازی رم و فضای دیسک روی سیستم محلی ویندوز (۶ گیگابایت رم) پس از انتقال ۱۰۰٪ بیلد سنگین، کامپایل نیتیو، تست و بسته‌بندی APK/AAB به GitHub Actions.

## ۱. فایل‌ها و پوشه‌های حذف‌شده (منحصراً ساخته‌شده توسط Antigravity در اجرای قبلی)

| مسیر حذف‌شده | حجم آزادشده | دلیل حذف |
|---|---:|---|
| `C:\Users\Taha\.gemini\antigravity\scratch\vega-tools` | `562.1 MB` | آرشیو و پوشه‌های استخراج‌شده Go 1.27.5 و Gradle 8.14.9، zip فونت‌ها (فونت‌ها قبلاً در `core/designsystem/src/main/res/font/` استخراج شده‌اند) و اسکریپت‌های کمکی دانلود |
| `C:\Users\Taha\.gemini\antigravity\scratch\vega-vpn\third_party\src` | `151.7 MB` | کلون‌های کم‌عمق ۹ مخزن upstream که از این پس در GitHub Actions با تگ دقیق از `third_party/VERSIONS.toml` کلون و کش می‌شوند |
| `C:\Users\Taha\.gemini\antigravity\scratch\vega-vpn\engine\openvpn\src\main\cpp\third_party\*` | `0.0 MB` (junction) | حذف ۴ اتصال junction به `third_party\src` تا هیچ لینک شکسته باقی نماند |
| `C:\Users\Taha\.gemini\antigravity\scratch\vega-vpn\.gradle` | `0.2 MB` | کش محلی Gradle |
| `C:\Users\Taha\.gemini\antigravity\brain\f2ef1351-b2d4-483d-b8cb-c3b792a76bb8\scratch` | `< 0.1 MB` | اسکریپت‌های کمکی پرس‌وجوی نسخه (`query_versions.py`, `query_maven_and_ovpn.py`, `audit_and_compat.py`, `inspect_engines.py`, `check_aar_meta.py`, `find_api36_versions.py`) |

**مجموع فضای آزادشده در پروژه و پوشه‌های موقت:** **`~714.0 MB`**  
**فرآیندهای فعال Java/Gradle پس از پاک‌سازی:** `0` (هیچ دیمن معلقی باقی نماند)

## ۲. سلامت فایل‌های ضروری پروژه پس از پاک‌سازی

- فایل‌های Gradle Wrapper: سالم (`gradlew` 8,733 B، `gradlew.bat` 2,937 B، `gradle-wrapper.properties` 253 B، `gradle-wrapper.jar` 44,309 B)
- فونت‌های محلی OFL: هر ۱۱ فایل سالم (`inter_*.ttf`، `vazirmatn_*.ttf`، `jetbrains_mono_*.ttf`)
- بریج Layer-3: فایل `engine/tunbridge/libs/hev-socks5-tunnel-2.21.0.aar` سالم (625,470 B، تراز ۱۶ KB تأییدشده)
- هیچ فایل کاربری یا برنامه از پیش موجودی لمس نشده است.

## ۳. پکیج‌های مشترک `C:\Android` (حذف نشدند — صرفاً گزارش و دستور اختیاری کاربر)

پکیج‌های زیر در مسیر مشترک `C:\Android` در اجرای قبلی نصب شده‌اند. برای حفظ ایمنی، **هیچ‌یک حذف نشدند**:

| مسیر | حجم فعلی | وضعیت |
|---|---:|---|
| `C:\Android\ndk\28.2.13676358` | `2,173.0 MB` | نصب‌شده |
| `C:\Android\platforms\android-36` | `101.3 MB` | نصب‌شده |
| `C:\Android\cmake\3.31.6` | `46.4 MB` | نصب‌شده |
| `C:\Android\build-tools\36.0.0` | `0.0 MB` | پوشه خالی/ناقص |

در صورت تمایل، می‌توانید این موارد را شخصاً با دستور اختیاری زیر حذف کنید (مجموعاً ~2.32 GB آزاد می‌شود):

```powershell
# اختیاری — فقط در صورت عدم نیاز به بیلد محلی اندروید روی این سیستم
& "C:\Android\cmdline-tools\latest\bin\sdkmanager.bat" --uninstall "ndk;28.2.13676358" "platforms;android-36" "cmake;3.31.6" "build-tools;36.0.0"
```
