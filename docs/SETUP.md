# راه‌اندازی

راهنمای کامل و سه‌زبانه در `docs/Manual.html` است. این فایل خلاصهٔ دستورات است.

## روش کار

ریپوی **private** با حساب GitHub خودت. تا وقتی اپ نهایی نشده چیزی پخش نمی‌شود. وقتی نهایی شد: اگر امن بودی ریپو را عمومی کن، اگر در خطر بودی حذفش کن (بخش «حذف یا عمومی‌کردن» در Manual).

## پیش‌نیازها (Ubuntu)

```bash
sudo apt update
sudo apt install -y git gh zip unzip rsync adb python3-markdown
git --version
gh --version
```

## مسیر پروژه (یک بار)

پوشهٔ پروژه می‌تواند هرجا باشد. مسیرش را در متغیر `CHPA` ذخیره کن:

```bash
# مسیر را با پوشه‌ای عوض کن که .git در آن است
echo 'export CHPA="/path/to/chpa"' >> ~/.bashrc
source ~/.bashrc
echo "$CHPA"
ls "$CHPA/.git"
```

مسیری که نام واقعی‌ات در آن است را داخل فایل‌های پروژه ننویس؛ فقط در `~/.bashrc` خودت نگه دار.

## تنظیم هویت Git (یک بار)

در GitHub: Settings، بخش Emails، دو گزینهٔ «Keep my email addresses private» و «Block command line pushes that expose my email» را فعال کن و آدرس noreply را بردار.

```bash
git config --global user.name "USERNAME"
git config --global user.email "ID+USERNAME@users.noreply.github.com"
git config --global init.defaultBranch main
gh auth login
gh auth status
```

## چرخهٔ به‌روزرسانی (هر مرحله)

```bash
rm -rf /tmp/chpa-new && mkdir /tmp/chpa-new
unzip -q ~/Downloads/chpa-step-04b.zip -d /tmp/chpa-new
rsync -a --delete --exclude='.git' /tmp/chpa-new/chpa/ "$CHPA"/
cd "$CHPA"
git add -A
git status --short
git commit -m "Step 04b: contacts and database upgrade"
git push
gh run watch
```

`--exclude='.git'` پوشهٔ `.git` را نگه می‌دارد. `--delete` فایل‌هایی را که در نسخهٔ جدید نیستند پاک می‌کند؛ پس هیچ فایل مهمی (مثل keystore) داخل پوشهٔ پروژه نگه نداری.

## دریافت و نصب APK

```bash
gh run list --limit 3
gh run download RUN_ID --name debug-apk
adb devices
adb install -r app-debug.apk
```

با `-r` نصب روی نسخهٔ قبلی انجام می‌شود و اطلاعات برنامه (رمز، شناسه) می‌ماند. بعد از تست، USB debugging را در گوشی خاموش کن.

## بررسی‌ها با adb (فقط نسخهٔ debug)

دیتابیس رمزشده است (نباید متن `SQLite format 3` را ببینی):

```bash
adb shell run-as org.pocketpad.app ls databases
adb exec-out run-as org.pocketpad.app cat databases/pad.db | head -c 32 | xxd
```

بعد از «پاک کردن همه چیز» نباید دیتابیس یا فایل قفل مانده باشد:

```bash
adb shell run-as org.pocketpad.app ls -la databases no_backup
```

## بررسی Tor با adb (فقط نسخهٔ debug)

```bash
adb shell run-as org.pocketpad.app ls no_backup/tor
adb shell ps -A | grep -i tor
```

وقتی وصل هستی، فایل‌های Tor باید دیده شوند. بعد از «پاک کردن همه چیز» نباید پوشه یا پردازشی بماند.

## بررسی آدرس onion با adb (فقط نسخهٔ debug)

```bash
adb exec-out run-as org.pocketpad.app cat no_backup/onion.bin | xxd | head
adb shell run-as org.pocketpad.app ls -la no_backup
```

فایل `onion.bin` باید بایت‌های تصادفی باشد (کلید رمزشده است). بعد از «پاک کردن همه چیز» نباید وجود داشته باشد.

## بررسی پل‌های ذخیره‌شده با adb (فقط نسخهٔ debug)

```bash
adb exec-out run-as org.pocketpad.app cat no_backup/bridges.bin | xxd | head
```

باید بایت‌های تصادفی باشد (رمزشده است). بعد از «پاک کردن همه چیز» نباید وجود داشته باشد.

## ارتقای دیتابیس (مرحلهٔ ۴b)

قبل از نصب، «تنظیمات، شناسهٔ تو» را باز کن و کد را روی کاغذ بنویس. بعد از نصب با `adb install -r` و باز کردن قفل، همان کد باید دیده شود. اگر خطا دیدی:

```bash
adb logcat -d | grep -i -E "room|sqlite|migrat|pocketpad" | tail -40
```

## اگر در خطر بودی (حذف)

```bash
echo "$CHPA"        # اول مطمئن شو مسیر درست است
gh auth refresh -h github.com -s delete_repo
gh repo delete USERNAME/chpa --yes
rm -rf "$CHPA" /tmp/chpa-new ~/Downloads/chpa-step-*.zip
gh auth logout
```

حذف ریپو تضمین پاک‌شدن همهٔ کپی‌ها نیست؛ زود تصمیم بگیر.

## بازسازی راهنماها

بعد از ویرایش `docs/src/manual.body.html` یا فایل‌های Markdown:

```bash
python3 tools/build_docs_html.py
```
