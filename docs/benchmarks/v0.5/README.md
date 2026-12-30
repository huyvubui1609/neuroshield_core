# v0.5 benchmark: BlazeFace short-range on LiteRT 2.5.0

One real device, by the owner's decision; the roadmap had asked for two. BrowserStack App Automate, the planned source
of more devices, had no testing time left.

| | |
| :--- | :--- |
| Device | Xiaomi POCO X7 Pro (`2412DPC0AG`) |
| SoC | MediaTek MT6899, arm64-v8a |
| Android | 16 (API 36) |
| Date | 2026-12-30 |
| Conditions | on battery at about 50%, thermal status 0 (none) before each run, wireless ADB, debug build |
| Runs | three, each in a fresh process, 20 seconds apart |

Each run loads the model on one accelerator, does 10 warm-up inferences and times the next 100
(`InferenceBenchmarkDeviceTest`). One timed inference is the input write (196,608 bytes), the model run and the
readback of both outputs, on a fixed synthetic input. Camera capture, preprocessing and box decoding are not in it.

| Accelerator | Run | p50 ms | p95 ms | p99 ms | Init ms | First run ms |
| :--- | :--- | ---: | ---: | ---: | ---: | ---: |
| CPU, XNNPACK, 2 threads | 1 | 1.450 | 1.814 | 2.010 | 30.9 | 5.5 |
| | 2 | 1.497 | 2.044 | 2.463 | 30.8 | 6.7 |
| | 3 | 1.501 | 2.102 | 2.343 | 30.2 | 6.4 |
| GPU, LiteRT GPU accelerator | 1 | 5.806 | 6.713 | 7.266 | 420.6 | 6.3 |
| | 2 | 5.744 | 6.733 | 7.077 | 416.0 | 6.8 |
| | 3 | 5.983 | 6.723 | 6.974 | 415.4 | 8.3 |

Init is the time to load the model on that accelerator. The CPU is loaded first, so its init includes creating the
LiteRT environment for the process. First run is the first inference after loading.

On this phone the CPU is about four times faster than the GPU for this 230 KB model, and loads in a fourteenth of
the time. Google's own figures for the same model on a Pixel 6 point the same way (2.94 ms CPU, 7.41 ms GPU for the
whole MediaPipe task).

The GPU loaded on this phone, so no failover happened and none was timed here. The only failover timings are from the
x86_64 emulator, where LiteRT cannot compile the model for the GPU: 639 ms and 811 ms when the failed GPU attempt was
the first model load of the process, 41 ms and 42 ms when it was not.

## Same device, same day: correctness

From `FaceDetectionDeviceTest` and `FramePreprocessorNativeTest` on the phone:

| Check | Result |
| :--- | :--- |
| NEON preprocessor against the Kotlin reference, YUV and RGBA, four rotations | within 1e-4 everywhere |
| IoU with MediaPipe's box for `portrait.jpg`, CPU, RGBA / YUV / rotated | 0.900 / 0.897 / 0.900 |
| Same, with the GPU running the model | 0.901, score 0.899 |
| Native heap after 1,000 frames | 960 bytes smaller |

## Files

`run1`, `run2` and `run3` hold the collector's output with all 100 latencies per accelerator. Reproduce with a phone
on ADB: `./tooling/benchmark/collect-benchmark.ps1 -Adb -Out docs/benchmarks/v0.5/run1`.
