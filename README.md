# GlassCam — ফোনে APK বানানোর গাইড

কম্পিউটার ছাড়া, শুধু ফোন দিয়ে। GitHub ফ্রিতে APK বানিয়ে দেবে।

## ১. দরকারি জিনিস
- GitHub অ্যাকাউন্ট (ফ্রি): github.com
- F-Droid থেকে **Termux** অ্যাপ (Play Store-এরটা পুরোনো, ওটা নিস না)

## ২. GitHub-এ খালি রিপোজিটরি বানা
1. ব্রাউজারে github.com → New repository
2. নাম: `GlassCam`, **Public**, README/gitignore কিছু যোগ করিস না
3. Create repository

## ৩. টোকেন বানা (পুশ করার পাসওয়ার্ড)
GitHub → Settings → Developer settings → Personal access tokens → Tokens (classic) → Generate new token
- scope: `repo` আর `workflow` দুটোই টিক দে
- টোকেনটা কপি করে রাখ (একবারই দেখাবে)

## ৪. Termux-এ কোড পুশ কর
```
termux-setup-storage
pkg update -y && pkg install -y git unzip
cd ~
unzip ~/storage/downloads/glasscam.zip
cd glasscam
git init -b main
git config user.name "তোর নাম"
git config user.email "তোর ইমেইল"
git add -A
git commit -m "first commit"
git remote add origin https://github.com/তোর-ইউজারনেম/GlassCam.git
git push -u origin main
```
পাসওয়ার্ড চাইলে **টোকেনটা** পেস্ট কর।

## ৫. APK নামা
1. GitHub-এ রিপোজিটরি → **Actions** ট্যাব → "Build APK" চলছে (৫-১০ মিনিট)
2. সবুজ টিক এলে ওই রানে ঢুক → নিচে **Artifacts** → `GlassCam-debug-apk`
3. zip নামিয়ে খুলে `app-debug.apk` ইনস্টল কর (Unknown sources অন করা লাগবে)

## ৬. বিল্ড ফেল করলে
Actions-এ লাল ক্রসে ঢুকে এরর লগটা কপি করে আমাকে পাঠা, ঠিক করে দেব।

## এই ভার্সনে কী আছে
- ফোটো আর ভিডিও মোড
- ভিডিও: 1080p 60 (ডিফল্ট), 1080p 30, 2K 30
- ফ্ল্যাশ/টর্চ, স্টেবিলাইজেশন, 3:4 / 9:16, গ্রিড, টাইমার, এক্সপোজার
- জুম বাটন 0.5 / 1× / 2 / 3 / 5, ফ্রন্ট-ব্যাক সুইচ
- গ্লাস স্টাইল UI, হলুদ অ্যাকসেন্ট
- সেভ হয় `Pictures/GlassCam` আর `Movies/GlassCam`-এ

## পরের ধাপে আসবে
- LUT / LOG কালার গ্রেডিং (GPU শেডার দিয়ে লাইভ প্রিভিউ আর রেকর্ডিং)
- Cinematic আর Portrait মোড
- 0.5× জুম তোর ফোনে কাজ করবে কিনা সেটা টেস্টের পর নিশ্চিত হবে
