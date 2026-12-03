# Bass EQ — System-wide Bass Equalizer (Android)

Poweramp Equalizer-এর মতো একটি গ্লোবাল ইকুয়ালাইজার, যেটা বেজ উন্নতির দিকে ফোকাস করে বানানো।

## GitHub থেকে APK বানানোর নিয়ম
1. নতুন একটি GitHub repository খুলুন।
2. জিপ এক্সট্রাক্ট করে **ভেতরের সব ফাইল ও ফোল্ডার** (`.github` সহ) repo-র root-এ আপলোড করুন।
   - `.github/workflows/build.yml` অবশ্যই থাকতে হবে। ওয়েব আপলোডে hidden ফোল্ডার না এলে
     Add file → Create new file-এ `.github/workflows/build.yml` লিখে ফাইলের কনটেন্ট পেস্ট করুন।
3. `main` বা `master` ব্রাঞ্চে push হলেই **Actions → Build APK** চলবে (চাইলে "Run workflow" দিয়ে হাতেও চালানো যায়)।
4. বিল্ড শেষে রান পেজের নিচে **Artifacts → BassEQ-debug-apk** থেকে APK ডাউনলোড করুন।

(Gradle wrapper লাগে না — workflow নিজেই Gradle 8.9 ইনস্টল করে।)

## প্রথমবার ব্যবহার
1. অ্যাপ খুলে Notification ও Bluetooth permission দিন।
2. "Disable battery limit" চাপুন এবং ব্যাটারি "Unrestricted" করুন।
3. মিউজিক প্লেয়ার (YouTube Music, Spotify, VLC, Poweramp ইত্যাদি) চালান — অ্যাপ নিজে থেকে ওই প্লেয়ারের সেশনে ইফেক্ট বসাবে।
4. Bluetooth Hi-Res: Developer options → Bluetooth audio codec = LDAC, sample rate 96 kHz, 24 bit।

## কীভাবে কাজ করে
- প্লেয়ার অ্যাপ `OPEN_AUDIO_EFFECT_CONTROL_SESSION` ব্রডকাস্ট পাঠালে অ্যাপ ওই audio session-এ ইফেক্ট লাগায়।
- Android 9+ : `DynamicsProcessing` (10-band EQ + preamp + limiter); পুরনো/গ্লোবাল: `Equalizer`।
- সাথে `BassBoost` (sub-bass) ও `LoudnessEnhancer`।
- Foreground service + boot receiver দিয়ে সবসময় ব্যাকগ্রাউন্ডে চলে।

## ফুল গ্লোবাল মোড (যেকোনো অ্যাপে স্টেবল EQ)
যেসব অ্যাপ নিজে থেকে সেশন ঘোষণা করে না, তাদের ধরার জন্য একবার এই কমান্ড চালান (PC থেকে adb, অথবা ফোনে Shizuku/LADB):

    adb shell pm grant com.ahmedmunna.basseq android.permission.DUMP

তারপর অ্যাপ Force stop করে আবার খুলুন। এরপর অ্যাপ প্রতি ২ সেকেন্ডে চলমান অডিও সেশন খুঁজে ইফেক্ট বসায় এবং
হারিয়ে গেলে নিজে আবার লাগায়। "ACTIVE APPS" কার্ডে প্রতিটি অ্যাপের সুইচ ও "+ Add app" আছে।

## সীমাবদ্ধতা
- যেসব অ্যাপ audio session ঘোষণা করে না, তাদের ওপর ইফেক্ট নাও পড়তে পারে।
- Session 0 (সত্যিকারের গ্লোবাল) নতুন Android/কিছু ডিভাইসে কাজ করে না।
- Bluetooth কোডেক/স্যাম্পল রেট Android সিস্টেম ঠিক করে, অ্যাপ বদলাতে পারে না।
