# Third-Party Notices

NeuroShield Core is licensed under the [PolyForm Noncommercial License 1.0.0](LICENSE). The items below are not
covered by that license. They keep their own.

| Item | Where | Copyright holder | License |
| :--- | :--- | :--- | :--- |
| MediaPipe BlazeFace short-range model (`blaze_face_short_range.tflite`), unmodified | `core/ai-litert/src/main/assets/` | Google LLC | [Apache License 2.0](licenses/Apache-2.0.txt) |
| LiteRT 2.5.0 (`com.google.ai.edge.litert:litert`, `litert-gpu`) | Gradle dependency of `:core:ai-litert`, not vendored | Google LLC | Apache License 2.0. LiteRT's own third-party notices ship inside its AARs (`THIRD_PARTY_NOTICE.txt`). |
| ML Kit GenAI Prompt API 1.0.0 (`com.google.mlkit:genai-prompt`) and its Google Play services dependencies | Gradle dependency of `:core:genai`, not vendored | Google LLC | [ML Kit Terms of Service](https://developers.google.com/ml-kit/terms) |
| Guava 33.7.2 | Gradle dependency through LiteRT, version forced in `:core:ai-litert` | The Guava Authors | Apache License 2.0 |
| `org.json:json` | Unit tests only | JSON.org | Public domain |
| `portrait.jpg` from MediaPipe's test assets | `app/src/androidTest/assets/`, tests only | The MediaPipe Authors | Apache License 2.0 (the MediaPipe repository license) |

Sources, checksums and model details are in [docs/models.md](docs/models.md).
