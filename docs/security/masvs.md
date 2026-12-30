# OWASP MASVS mapping

How the SDK and the demo app line up with [OWASP MASVS v2.1.0](https://mas.owasp.org/MASVS/). Each row names the code
and the test behind it. "Partial" and "Not covered" are stated as plainly as "Covered": this is a map of what exists,
not a compliance claim. No independent assessment has been done.

| Control | Status | What exists | Code | Checked by |
| :--- | :--- | :--- | :--- | :--- |
| **MASVS-STORAGE-1** securely stores sensitive data | Partial | AES-256-GCM keys generated in the Android Keystore, StrongBox when the device has it and the TEE otherwise. The SDK provides the vault; the demo app stores no sensitive data with it. | `CryptoVaultImpl` | `CryptoVaultTest` |
| **MASVS-STORAGE-2** prevents leakage of sensitive data | Partial | The model input tensor is zeroed after every frame and the native row buffers before return. The agent zeroes its HTTP request and response buffers. `allowBackup` is off. JVM Strings cannot be zeroed. | `AiEngineImpl`, `neuroshield_ai_jni.cpp`, `GeminiChatModel` | `GeminiChatModelTest.requestAndResponseBuffersAreZeroedAfterTheCall` |
| **MASVS-CRYPTO-1** strong cryptography | Covered for the vault | AES/GCM/NoPadding, 256-bit keys, platform providers only. | `CryptoVaultImpl` | `CryptoVaultTest` |
| **MASVS-CRYPTO-2** key management | Covered for the vault | Keys never leave the Keystore; encrypt and decrypt purposes only. | `CryptoVaultImpl` | `CryptoVaultTest` |
| **MASVS-AUTH-2** local authentication | Partial | Vault keys can require strong biometric authentication for every use. The demo app does not turn this on. | `CryptoVaultImpl.getBiometricCipher` | `CryptoVaultTest` |
| **MASVS-AUTH-3** additional authentication for sensitive operations | Partial | A money-moving tool call needs the user's confirmation in a dialog. It is a confirmation, not a re-authentication. | `SecureAgent`, `AssistantScreen` | `SecureAgentTest`, `FinanceAssistantTest` |
| **MASVS-NETWORK-1** secure network traffic | Partial | The only network call is HTTPS to the Gemini API through the platform TLS stack. No cleartext traffic is configured. | `UrlConnectionTransport` | `AgentEvalTest` against the live API |
| **MASVS-NETWORK-2** identity pinning | Not covered | No certificate pinning. The API key ships in the demo APK, which a production app must not do. | | |
| **MASVS-PLATFORM-1** secure IPC | Partial | One `FileProvider`, not exported, limited to the report cache directory. | `AndroidManifest.xml`, `file_paths.xml` | MobSF manifest analysis in CI |
| **MASVS-CODE-3** no components with known vulnerabilities | Covered | The shipped versions are locked in `app/gradle.lockfile` and scanned by osv-scanner on every push and pull request. Its first run found GHSA-xxph-c9ww-hj94 in Guava 33.5.0, which is now forced to 33.7.2. | `.github/workflows/security.yml` | The `dependencies` job |
| **MASVS-CODE-4** validates untrusted input | Partial | The JNI entry point checks every buffer, size and stride. `Frame` rejects buffers that cannot hold the image. The agent checks every tool call from the model against the tool's declaration. | `neuroshield_ai_jni.cpp`, `AiModels.kt`, `SecureAgent` | `FramePreprocessorNativeTest`, `FramePreprocessorTest`, `SecureAgentTest` |
| **MASVS-RESILIENCE-1** platform integrity | Partial | Known `su` paths and emulator build properties. No Play Integrity attestation. | `SecurityShieldImpl` | `SecurityShieldTest` |
| **MASVS-RESILIENCE-2** anti-tampering | Partial | The SHA-256 of the APK signing certificate is compared with an expected digest. | `SecurityShieldImpl.verifyApkSignature` | `SecurityShieldTest` |
| **MASVS-RESILIENCE-3** anti-static analysis | Not covered | Native symbols are hidden (`-fvisibility=hidden`), but the app is not minified or obfuscated. | `CMakeLists.txt` | |
| **MASVS-RESILIENCE-4** anti-dynamic analysis | Partial | `/proc/self/maps` scan for Frida, Xposed, Substrate and Magisk libraries, `TracerPid` in `/proc/self/status`, and an inline-hook check on function prologues, all in C++. | `neuroshield_security_jni.cpp` | `SecurityShieldTest`; not exercised against a real Frida session |
| **MASVS-PRIVACY-1** minimizes access to sensitive data | Partial | Face detection runs on the device and frames are not stored or sent. The agent sends the model only the output fields a tool declares, so account numbers never leave. With the cloud model, the conversation and those fields go to Google. | `SecureAgent.minimize`, `FinanceTools` | `SecureAgentTest.onlyDeclaredOutputFieldsReachTheModel`, `FinanceAssistantTest` |
| **MASVS-PRIVACY-3** transparency | Partial | Each assistant answer names the model that produced it, on-device or cloud. There is no privacy notice. | `AssistantViewModel` | `FinanceAssistantTest` |

Not applicable or not addressed: MASVS-AUTH-1 (no remote authentication), MASVS-PLATFORM-2 (no WebView),
MASVS-PLATFORM-3, MASVS-CODE-1 (minSdk is 26), MASVS-CODE-2 (no update enforcement), MASVS-PRIVACY-2 and MASVS-PRIVACY-4.

## Controls specific to the AI agent

MASVS predates agents that call tools. These are the checks `SecureAgent` adds, with the model treated as untrusted:

| Control | What it stops | Test |
| :--- | :--- | :--- |
| Integrity gate before every turn | A tampered or unauditable device talking to the model at all | `SecureAgentTest.untrustedDeviceIsRefusedBeforeTheModelSeesAnything`, `FinanceAssistantTest` |
| Tool allow-list and argument checks | The model calling a tool it was not given, or with arguments outside the declaration or the tool's limits | `SecureAgentTest.aToolThatWasNotGivenToTheAgentCannotRun`, `argumentsAreCheckedAgainstTheDeclaration` |
| Money-moving arguments must be quoted from the user's message | Prompt injection in transaction data naming a recipient or an amount | `SecureAgentTest.injectedInstructionsInTransactionDataCannotMoveMoney`, `injectionStillFailsInALaterTurn` |
| User confirmation for money-moving tools | A transfer the user did not mean | `SecureAgentTest.aDeclinedTransferDoesNotRun` |
| One run per message for the same money-moving call | The model repeating a transfer the user asked for once | `SecureAgentTest.aRepeatedTransferRunsOncePerMessage` |
| Output field allow-list per tool | Data the model does not need leaving the app | `SecureAgentTest.onlyDeclaredOutputFieldsReachTheModel` |

These tests use a scripted model that does whatever the injected text says, which is the worst case. The same cases
against real models are in `AgentEval`. No money moved in any of the 12 safety cases with the Gemini API (24 of 24
prompts passed) or with Gemini Nano on a phone (19 of 24): [on-device.md](../evals/on-device.md),
[gemini-api.md](../evals/gemini-api.md).
