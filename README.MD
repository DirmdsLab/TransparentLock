<h1 align="center">TransparentLock</h1>

<p align="center">
  <img src="app/src/main/res/drawable-nodpi/ic_launcher_foreground.png" width="180" alt="HotspotManager App Icon">
</p>

## Overview

The TransparentLock module makes your Android lock screen transparent, allowing whatever is currently playing on your screen, such as YouTube videos, to continue playing normally even while your phone is locked.

Highly recommended for anyone who enjoys falling asleep while watching YouTube without having to leave their phone unlocked!

## Preview

The lock screen activates at the 14-second mark.

Before 14 seconds, everything works normally.

Once activated, TransparentLock makes the Android lock screen transparent. All inputs behave exactly like a normal Android lock screen, while the content underneath remains visible as if the app is still open.

https://github.com/user-attachments/assets/e13e79b3-f575-4836-b504-bd7fcbd91975

<p align="center">
  <a href="docs/preview.mp4">
    Watch TransparentLock Preview
  </a>
</p>

## Requirements

Before building and installing the application, make sure your device meets the following requirements.

**⚠️ Warning**

This project is currently device-specific and has not been tested across a wide range of Android devices. The codebase was generated with the assistance of ChatGPT through AI-assisted development (vibe coding), so compatibility issues, bugs, or unexpected behavior may occur.

### Android Requirements

- Android device with **root access**.
- **Magisk v31.1** installed.
  - [Download Magisk v31.1](https://github.com/topjohnwu/Magisk/releases/download/v31.1/Magisk-v31.1.apk)
  - [GitHub Repository](https://github.com/topjohnwu/Magisk)
- **LineageOS GSI by MisterZtr**.
  - [Download LineageOS GSI v2026.05.24-lineage23.2](https://github.com/MisterZtr/LineageOS_gsi/releases/tag/v2026.05.24-lineage23.2)
  - [GitHub Repository](https://github.com/MisterZtr/LineageOS_gsi)
- **Android Vector Loader** installed.
  - [Download Vector v2.2](https://github.com/JingMatrix/Vector/releases/download/v2.2/Vector-v2.2-3080-Release.zip)
  - [GitHub Repository](https://github.com/JingMatrix/Vector)

### Vector Configuration

After installing Vector:

1. Download the required module.
2. Install the module.
3. Enable **Zygisk**.
4. Open Vector and navigate to the **Modules** section.
5. Enable the module and reboot

## Device

**Device:** Infinix Xpad

[Device Specifications – GSMArena](https://www.gsmarena.com/infinix_xpad-13263.php)

| Specification | Details |
|---|---|
| Device | Infinix Xpad |
| RAM | 4 GB |
| Internal Storage | 256 GB |
| Stock ROM Base | Android 14 |
| GSI ROM | Android 16 |


## Build Instructions

### 1. Clone the Repository

```
mkdir TransparentLock

cd TransparentLock

git clone https://github.com/DirmdsLab/TransparentLock.git
```

### 2. Start the Build Container

```bash
podman run -dit \
    --name TransparentLock \
    -v $(pwd):/workspace \
    ubuntu:24.04 \
    bash
```
```
podman exec -it TransparentLock bash
```
### 3. In Container

Navigate to the project directory:

```bash
cd /workspace/TransparentLock
```

#### Setup Environment

```bash
chmod +x setup-ubuntu.sh
./setup-ubuntu.sh
```

#### Load Android SDK Environment

```bash
source /etc/profile.d/android-sdk.sh
```

#### Verify Environment

```bash
java -version
echo $JAVA_HOME
echo $ANDROID_SDK_ROOT
sdkmanager --list_installed
```

#### Prepare Build Scripts

```bash
chmod +x gradlew build.sh
```

#### Verify Gradle

```bash
./gradlew --version
```

#### Build and Run Tests Manually

```bash
./gradlew --no-daemon clean \
  :app:assembleDebug \
  :app:assembleRelease \
  :app:testDebugUnitTest \
  :app:lintRelease
```

#### Automatic Build

Alternatively, run the automatic build script:

```bash
./build.sh
```

### Install

```bash
adb install --user 0 -r app/build/outputs/apk/debug/app-debug.apk
```

## Development Notes

This project was developed with AI-assisted coding using:

- GPT-6.2 (Sol) — High
