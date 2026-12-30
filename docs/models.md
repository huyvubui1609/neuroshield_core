# Models

One model ships with the SDK. It lives in `core/ai-litert/src/main/assets/` and is loaded by `LiteRtBackend`.

## blaze_face_short_range.tflite

| | |
| :--- | :--- |
| Name | MediaPipe BlazeFace (short-range) face detector |
| Source | <https://storage.googleapis.com/mediapipe-models/face_detector/blaze_face_short_range/float16/1/blaze_face_short_range.tflite> |
| Model card | [MediaPipe BlazeFace Model Card (Short Range)](https://storage.googleapis.com/mediapipe-assets/MediaPipe%20BlazeFace%20Model%20Card%20(Short%20Range).pdf), SHA-256 `cd335c06fc0de7807cd815a0777a697932598bcdb28fa98adaaabf847485f758` |
| License | Apache License 2.0. The model card says "Licensed under: Apache License, Version 2.0". See [THIRD_PARTY_NOTICES.md](../THIRD_PARTY_NOTICES.md). |
| Size | 229,746 bytes |
| SHA-256 | `b4578f35940bf5a1a655214a1cce5cab13eba73c1297cd78e1a04c2380b0152f` |
| Weights | float16 in the file, float32 tensors at run time |
| Input | `[1, 128, 128, 3]` float32, RGB scaled to [-1, 1]. The image keeps its aspect ratio and is padded with black. |
| Outputs | `regressors [1, 896, 16]` float32: per anchor, a box (centre x, centre y, width, height) and 6 keypoints, as offsets in input pixels. `classificators [1, 896, 1]` float32: one logit per anchor. |

`ModelAssetTest` fails the build if the bundled file stops matching the size and checksum above.

### What the SDK does with the outputs

`BlazeFaceDecoder` follows MediaPipe's `face_detection.pbtxt` and `face_detection_short_range.pbtxt`: 896 anchors
(a 16x16 grid with 2 anchors per cell, then an 8x8 grid with 6), sigmoid on the clipped logit, a score threshold of 0.5,
and non-maximum suppression at IoU 0.3. Two things differ from MediaPipe:

- Suppression is greedy. MediaPipe blends overlapping boxes (weighted NMS), which is steadier from frame to frame.
- Only the box is decoded. The 6 keypoints are ignored.

### Limits, from the model card

The model is built for faces within about 2 metres of a phone camera. It detects faces. It does not identify people,
and it does not tell a live face from a photo of one: the SDK has no liveness check.

### Checked against MediaPipe

`FaceDetectionDeviceTest` runs the bundled model through the whole pipeline on MediaPipe's own test image and
compares the box with the one MediaPipe publishes for it.

| Input | Where | Accelerator | IoU with MediaPipe's box | Score |
| :--- | :--- | :--- | ---: | ---: |
| RGBA frame | POCO X7 Pro, Android 16 | CPU | 0.900 | 0.900 |
| YUV 4:2:0 frame | POCO X7 Pro, Android 16 | CPU | 0.897 | 0.901 |
| RGBA frame turned 270 degrees, `rotationDegrees = 90` | POCO X7 Pro, Android 16 | CPU | 0.900 | 0.900 |
| RGBA frame | POCO X7 Pro, Android 16 | GPU | 0.901 | 0.899 |
| The three CPU rows above | API 35 x86_64 emulator | CPU | same to three decimals | same |

On the phone the preprocessor runs its NEON path; on the emulator, the scalar one. Latency on the phone is in
[docs/benchmarks/v0.5](benchmarks/v0.5/README.md).

The test requires an IoU of at least 0.7.

## Test data

`app/src/androidTest/assets/portrait.jpg` (820x1024, 176,561 bytes, SHA-256
`a6f11efaa834706db23f275b6115058fa87fc7f14362681e6abe14e82749de3e`) comes from MediaPipe's test assets:
<https://storage.googleapis.com/mediapipe-assets/portrait.jpg>. The expected detection (`xmin 283, ymin 115, width 234,
height 234`) is from <https://storage.googleapis.com/mediapipe-assets/portrait_expected_detection.pbtxt>. MediaPipe is
published under Apache License 2.0. The image is used by instrumented tests only and is not part of the SDK or the app.
