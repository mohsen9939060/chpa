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

## تنظیم هویت Git (یک بار)

در GitHub: Settings، بخش Emails، دو گزینهٔ «Keep my email addresses private» و «Block command line pushes that expose my email» را فعال کن و آدرس noreply را بردار.

```bash
git config --global user.name "USERNAME"
git config --global user.email "ID+USERNAME@users.noreply.github.com"
git config --global init.defaultBranch main
gh auth login
gh auth status
```

## اولین push (یک بار)

```bash
unzip -q ~/Downloads/chpa-step-01b.zip -d ~
cd ~/chpa
git init -b main
git add -A
git commit -m "Step 01: Android skeleton"
gh repo create chpa --private --source=. --remote=origin --push
gh repo view --json visibility
```

## چرخهٔ به‌روزرسانی (هر مرحله)

```bash
rm -rf /tmp/chpa-new && mkdir /tmp/chpa-new
unzip -q ~/Downloads/chpa-step-02b.zip -d /tmp/chpa-new
rsync -a --delete --exclude='.git' /tmp/chpa-new/chpa/ ~/chpa/
cd ~/chpa
git add -A
git status --short
git commit -m "Step 02b: ID and encrypted database"
git push
gh run watch
```

`--exclude='.git'` پوشهٔ `.git` را نگه می‌دارد. `--delete` فایل‌هایی را که در نسخهٔ جدید نیستند پاک می‌کند؛ پس هیچ فایل مهمی (مثل keystore) داخل `~/chpa` نگه نداری.

## دریافت و نصب APK

```bash
gh run list --limit 3
gh run download RUN_ID --name debug-apk
adb devices
adb install -r app-debug.apk
```

بعد از تست، USB debugging را در گوشی خاموش کن.

## بررسی رمزبودن دیتابیس (فقط نسخهٔ debug)

```bash
adb shell run-as org.pocketpad.app ls databases
adb exec-out run-as org.pocketpad.app cat databases/pad.db | head -c 32 | xxd
```

نباید متن `SQLite format 3` را ببینی؛ باید بایت‌های تصادفی باشد.

## اگر در خطر بودی (حذف)

```bash
gh auth refresh -h github.com -s delete_repo
gh repo delete USERNAME/chpa --yes
rm -rf ~/chpa /tmp/chpa-new ~/Downloads/chpa-step-*.zip
gh auth logout
```

حذف ریپو تضمین پاک‌شدن همهٔ کپی‌ها نیست؛ زود تصمیم بگیر.

## بازسازی راهنماها

بعد از ویرایش `docs/src/manual.body.html` یا فایل‌های Markdown:

```bash
python3 tools/build_docs_html.py
```
