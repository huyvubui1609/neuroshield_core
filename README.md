# NeuroShield Core 🛡️
> **Universal On-Device AI Pipeline, Hardened Mobile Security & Core Runtime Telemetry Harness**

[![Android API](https://img.shields.io/badge/API-26%2B-brightgreen.svg?style=flat)](https://android.com)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.0%2B-blue.svg)](https://kotlinlang.org)
[![NDK](https://img.shields.io/badge/NDK-r26%2B-orange.svg)](https://developer.android.com/ndk)
[![Inference](https://img.shields.io/badge/AI%20Runtime-LiteRT%20%7C%20ONNX-red.svg)](https://ai.google.dev/edge/litert)
[![Security](https://img.shields.io/badge/Security-StrongBox%20%7C%20TEE-purple.svg)](https://developer.android.com/privacy-and-security/cryptography)

---

## 📖 Overview
**NeuroShield Core** is an open-source, zero-dependency Native Mobile Infrastructure SDK (`libneuroshield.aar`) and interactive Benchmark Playground app designed to solve real-world edge intelligence and mobile security bottlenecks:
1. **On-Device AI Engine (`:core:ai`):** Dynamic accelerator routing (CPU NEON vs. GPU Vulkan vs. NPU NNAPI) for offline face anti-spoofing (liveness) and document edge detection.
2. **App Shield & Anti-Tamper (`:core:security`):** POSIX kernel `/proc/self/maps` inspection against Frida/Magisk dynamic injection, coupled with hardware-backed Android Keystore StrongBox cryptography.
3. **Core Telemetry Watchdog (`:core:telemetry`):** Non-intrusive sub-16ms frame jank logging (`AndroidX JankStats`) and cold-start tracing with negligible CPU overhead.

Detailed business requirements and architecture specifications can be found in [BRD.md](BRD.md).

---

## 🏗️ Architecture & Modules
```
neuroshield_core/
├── app/                          # Interactive Jetpack Compose Benchmark Playground
├── core/
│   ├── common/                   # Shared dispatchers, result monads, contracts
│   ├── ai/                       # TFLite / LiteRT / C++ JNI inference pipeline
│   ├── security/                 # Native /proc scanner, Keystore crypto, hook detector
│   └── telemetry/                # AndroidX JankStats, FrameMetrics, memory tracker
└── gradle/
    └── libs.versions.toml        # Gradle Version Catalog
```

---

## 🚀 Quick Start
Open `neuroshield_core` in **Android Studio** (Koala or newer) with JDK 17+ and Android NDK r26+ installed.
```bash
./gradlew assembleDebug
```
