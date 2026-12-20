# Pakka — catch the mistake on paper before the bank does

**Paper pe galti, bank se pehle pakdo.**
An Android app that helps people **fill** cheques and bank slips correctly and **checks** them before they reach the bank. All processing runs on the phone, works offline, and nothing leaves the device.

> iQOO Builders Cup 2026 · India Edition · Track: **FinTech & Commerce** · Team **Winner#1**

---

## Why

- India cleared **~57 crore cheques worth ₹71 lakh crore in 2025** ([RBI Payment System Report, Dec 2025](https://www.rbi.org.in/Scripts/PublicationsView.aspx?id=23813)).
- On a CTS cheque, **no correction is allowed except the date**; a wrong amount or payee means a fresh leaf ([RBI FAQ on cheque clearing](https://www.rbi.org.in/scripts/FS_FAQs.aspx?Id=175)).
- **"Amount in words and figures differ"** is a standard return reason ([SBI](https://sbi.bank.in/en/web/customer-care/reason-for-return), [RBI return memo](https://website.rbi.org.in/documents/87730/39016390/140611AA_D.pdf)).
- Hindi-first shopkeepers and first-time account holders who aren't confident writing English amounts hand their cheques and account details to agents or strangers. Field reports document fraud built on that dependence ([IDR](https://idronline.org/ground-up-stories/trapped-by-biometrics-the-rise-of-banking-scams-in-rajasthan/)).

Translation apps don't check paper. Voice form-fillers fill *digital* forms. **Nothing checks the physical cheque before the bank does.**

## What it does

| Mode | Flow |
|---|---|
| **Fill (चेक भरें)** | Say the amount in Hindi (*"saintalis hazaar aath sau pachaas"*). Pakka parses it, reads it back ("₹47,850, ठीक है?") and asks for the payee. Point the camera at the cheque: Pakka finds the paper and draws each field **on the paper itself**, tilting and moving with it, with exactly what to write. Capture it, and Pakka checks the paper against what you said. |
| **Check (चेक जाँचें)** | Scan any filled cheque (ML Kit Document Scanner, the in-app camera, or the gallery). Pakka reads it and applies the bank's rules: **words vs figures**, **stale (> 3 months) or post-dated date**, **empty payee**, **missing signature**. Each finding is explained in Hindi and English and spoken aloud. |
| **Slips (पर्ची)** | Cash deposit and withdrawal slips: Fill by voice, then check **every digit of the account number** against your details (kept encrypted, unlocked by fingerprint or screen lock), the amount, today's date, and the PAN rule for cash deposits above ₹50,000. |
| **Assisted mode** | For BC agents and CSC operators: a customer queue, a large customer-facing view, and a **hash-chained audit log** of every check (no images, no account numbers). |
| **Send to family** | Share the result as text through any app the person picks (WhatsApp, SMS), with account numbers masked to the last four digits. Pakka itself sends nothing. |
| **Blank-signature warning** | Home screen and the signature step of every fill guide: never sign a blank cheque or slip, whoever asks. Most "helper" fraud at the bank starts there. |
| **Agent trace** | Every step shows its engine and wall-clock time, plus model tokens and speed, battery temperature, thermal status and the **bytes the app used on the network** during the check, measured with `TrafficStats`. |
| **On-device AI lab** | Runs the same task on GPU, CPU and NPU and records latency, tokens/s, battery and temperature. Also runs the accuracy evaluation over a labelled test set. |

## Architecture

```mermaid
flowchart LR
    subgraph Sensors
      CAM[Camera · CameraX / ML Kit Doc Scanner]
      MIC[Microphone]
      SPK[Speaker]
    end
    subgraph Perception["Perception (on-device)"]
      TRK[Paper tracker · OpenCV<br/>edges + ORB homography]
      OCR[ML Kit Text Recognition v2]
      LAY[Layout detector<br/>printed anchors]
      VLM[Second reader · Gemma 4 E2B<br/>LiteRT-LM GPU/CPU · or NPU via GenieX]
      INK[Signature ink density]
      ASR[IndicConformer Hindi · sherpa-onnx<br/>fallback: Android recogniser]
    end
    subgraph Agent["Agent (deterministic, traced)"]
      HP[Hindi number parser<br/>साढ़े · डेढ़ · ढाई · सवा · पौने]
      FUS[Words fusion<br/>OCR + model, same parser]
      RULES[Cheque / slip rule engine]
      EXPL[Hindi + English explanations]
    end
    CAM --> TRK --> OCR --> LAY --> FUS --> RULES
    LAY --> VLM --> FUS
    CAM --> INK --> RULES
    MIC --> ASR --> HP --> RULES
    RULES --> EXPL --> SPK
```

**Design principles**

1. **The model never writes the amount.** Amount-to-words (Indian numbering) is deterministic, tested code. One wrong word voids a cheque.
2. **Verdicts come from rules, not from a model.** Each finding maps to a documented RBI/CTS or bank reason. The vision-language model only gives a *blind* second transcription of the words line: it never sees the figures or the amount you said, and its text goes through the same parser as the OCR text.
3. **Honest uncertainty.** If a reading needed fuzzy corrections, or the two readers disagree, Pakka says *"please re-check"* (warning), never a confident error. The same applies to an account number that is one digit off.
4. **Privacy by construction.** The app ships **without the INTERNET permission**: it is stripped from every library in the manifest, so Android itself guarantees cheque data can't leave the app. Models are bundled or sideloaded, never downloaded. `allowBackup=false`. The profile is AES-256-GCM encrypted with a Keystore key that needs a fingerprint or screen lock. The final permissions are camera, microphone and biometric.
5. **Signature: presence only.** Pakka never claims to verify a signature.
6. **Light on the phone.** No model runs on the camera path. Tracking runs at most ~12 fps on a 480-px frame, drops to 320 px when thermal headroom is low, and shows its own fps, frame time and CPU share.

## Status: built vs verified

Everything below is implemented and builds. Its logic has 85 unit tests, and 10 more tests run the real pipeline on a device: OCR on the five bundled specimens, paper tracking on rendered photos, and an empty frame. All pass on a Samsung Galaxy A36 (Android 17), where a sample check takes about half a second. **Real handwriting, voice and the optional models have not been measured yet**; numbers go in [docs/EVALUATION.md](docs/EVALUATION.md) only once measured.

| Capability | Built | Needs on a device |
|---|---|---|
| Hindi/Hinglish/digit amount parsing, amount-to-words, rule engines (cheque and slip) | ✅ unit-tested | — |
| Layout detection from printed anchors (Pay, Rupees, ₹, DDMMYYYY, sign) with CTS fallback | ✅ unit-tested on synthetic OCR boxes | 9/10 real cheques mapped correctly |
| OCR (ML Kit, bundled), with a second read for digits written in boxes (dates, account numbers) | ✅ all 5 specimens read correctly on a Galaxy A36 | accuracy on real handwriting |
| Second reader: Gemma 4 E2B on GPU/CPU (LiteRT-LM 0.20.1), fusion with OCR | ✅ fusion unit-tested | +10 pp on 50 cheques; median < 3 s; no throttling |
| Offline Hindi speech: IndicConformer via sherpa-onnx 2.0.4, endpointer, read-back | ✅ endpointer unit-tested | ≥ 95% on 50 spoken amounts, airplane mode |
| AR paper tracking (OpenCV 5.1: edges + ORB/RANSAC, smoothing), perspective-corrected capture | ✅ 1.1% corner error on a rendered tilted cheque, 4.3% while it moves (Galaxy A36) | drift < 5 mm, CPU < 40% |
| Deposit and withdrawal slips, encrypted profile, biometric unlock | ✅ rules unit-tested | Keystore and BiometricPrompt on a real phone |
| NPU reader (Qualcomm GenieX 0.12, snapdragon flavour), GPU/CPU/NPU benchmark | ✅ compiles | an SM8850-class phone with an AI Hub VLM bundle |
| Assisted mode, hash-chained audit log | ✅ chain unit-tested | — |
| Send to family, masked text | ✅ unit-tested | Share sheet not yet tried on a phone |

Slips use **Pakka's own generic layout**. Real slips differ by bank, so per-bank templates need measured real slips.

## Build and run

Requirements: JDK 17+, Android SDK (compileSdk 37.1 is downloaded automatically by AGP).

```bash
tools/fetch_voice.sh                           # once: Pakka's Hindi voice, 128 MB, checksum-verified
./gradlew :app:testStandardDebugUnitTest      # 85 unit tests
./gradlew :app:connectedStandardDebugAndroidTest   # 11 tests on a connected phone or emulator
./gradlew :app:assembleStandardRelease        # every phone, arm64: app/build/outputs/apk/standard/release/
./gradlew :app:assembleSnapdragonRelease      # adds the Qualcomm GenieX NPU runtime (~240 MB of native libs)
adb install -r app/build/outputs/apk/standard/release/app-standard-release.apk
```

Models are optional and sideloaded: see [docs/MODELS.md](docs/MODELS.md) (Gemma 4 E2B, NPU bundle) and
[docs/SPEECH.md](docs/SPEECH.md) (IndicConformer Hindi). Without them Pakka runs on ML Kit OCR and the
phone's speech recogniser, and the trace says so.

**Voice.** Pakka speaks with a bundled Hindi voice (Supertonic 3, female, run by sherpa-onnx on the CPU), so it
sounds the same on every phone and needs no speech pack. Before speaking, `HindiSpeech` writes every amount,
date and account digit out in Hindi words, in tested code, because the voice model garbles raw digits. Pakka
says its voice is computer-generated, as the model's licence asks. A build without `tools/fetch_voice.sh` uses
the phone's own Hindi voice instead.

Try it without paper: **Home → Try a sample cheque**, or **Slips → Try a sample slip**. These are
*specimens* (fictitious bank, watermarked "SPECIMEN"). Regenerate them with
`python3 -I tools/generate_samples.py` (fonts: Caveat and Kalam, SIL OFL, downloaded to `tools/fonts/`).

Measure accuracy and speed on a phone: **Home → On-device AI lab** (or long-press the logo). See
[docs/EVALUATION.md](docs/EVALUATION.md).

## Project layout

```
app/src/main/java/app/pakka/
├── core/amount/     IndianAmountWords · HindiNumberParser · EnglishAmountParser · WordsFusion · Fuzzy · LookalikeDigits
├── core/cheque/     ChequeModel (DocKind, layouts) · LayoutDetector · ChequeRules · ChequeDateParser
├── core/slip/       SlipRules · AccountCheck
├── core/geometry/   Homography · Quads · QuadSmoother
├── core/vision/     GlyphRow (finds the row of boxed digits)
├── core/voice/      Endpointer · HindiSpeech (numbers and dates into spoken Hindi)
├── core/audit/      AuditChain (hash-chained log)
├── vision/          ChequeReader · BoxedDigits · PaperTracker (OpenCV) · ImageSource
├── llm/             SecondReader · VlmReader (LiteRT-LM) · ModelStore
├── voice/           IndicAsr (sherpa-onnx) · VoiceInput · Speaker · NaturalVoice (Supertonic 3)
├── profile/         ProfileVault (Keystore AES-GCM) · Unlock (BiometricPrompt)
├── agent/           CheckAgent · Tracer · Vitals
├── eval/            EvalRunner · EvalScoring · Benchmark
└── ui/              Compose screens
app/src/snapdragon/  GenieX NPU backend      app/src/standard/  stub (no NPU runtime)
```

## Open-source models and libraries

| Component | Licence |
|---|---|
| Gemma 4 E2B (litert-community) | Apache-2.0 |
| AI4Bharat IndicConformer Hindi | MIT |
| Supertonic 3 voice (Supertone) | OpenRAIL-M weights, MIT code: [licence](app/src/main/assets/licenses/OpenRAIL-M-supertonic.txt) |
| LiteRT-LM, ML Kit | Apache-2.0 / Google APIs ToS |
| sherpa-onnx | Apache-2.0 |
| OpenCV | Apache-2.0 |
| Qualcomm GenieX SDK | see its licence |

## Team

Camera & AR · On-device AI & agent · Product, field research & pitch (lead)

---

*Pakka is a prototype. It assists people; it does not replace the bank's own checks.*
