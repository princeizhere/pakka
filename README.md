# Pakka — catch the mistake on paper before the bank does

**Paper pe galti, bank se pehle pakdo.**
An Android app that helps people **fill** cheques correctly and **checks** them before they reach the bank. All processing runs on the phone, works offline, and nothing leaves the device.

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
| **Fill (चेक भरें)** | Say the amount in Hindi (*"saintalis hazaar aath sau pachaas"*). Pakka parses it, confirms it aloud, and asks for the payee. Point the camera at the cheque: each field lights up **inside the cheque frame** with exactly what to write. Then capture it, and Pakka checks the paper against what you said. |
| **Check (चेक जाँचें)** | Scan any filled cheque (ML Kit Document Scanner, the in-app camera frame, or the gallery). Pakka reads it and applies the bank's rules: **words vs figures**, **stale (> 3 months) or post-dated date**, **empty payee**, **missing signature**. Each finding is explained in Hindi and English and spoken aloud. |
| **Agent trace** | Every step shows its engine and wall-clock time, plus battery temperature, thermal status and the **bytes the app used on the network** during the check, measured with `TrafficStats` rather than claimed. |

## Architecture

```mermaid
flowchart LR
    subgraph Sensors
      CAM[Camera · CameraX / ML Kit Doc Scanner]
      MIC[Microphone]
      SPK[Speaker]
    end
    subgraph Perception["Perception (on-device)"]
      OCR[ML Kit Text Recognition v2]
      MAP[CTS-2010 field map<br/>word-level placement]
      INK[Signature ink density]
      ASR[Android on-device speech recogniser]
    end
    subgraph Agent["Agent (deterministic, traced)"]
      HP[Hindi number parser<br/>साढ़े · डेढ़ · ढाई · सवा · पौने]
      EP[Fuzzy English amount parser]
      RULES[RBI / CTS rule engine]
      EXPL[Hindi + English explanations]
    end
    CAM --> OCR --> MAP --> EP --> RULES
    CAM --> INK --> RULES
    MIC --> ASR --> HP --> RULES
    RULES --> EXPL --> SPK
```

**Design principles**

1. **The LLM never writes the amount.** Amount-to-words (Indian numbering) is deterministic, tested code. One wrong word voids a cheque.
2. **Verdicts come from rules, not from a model.** Each finding maps to a documented RBI/CTS reason, so it can't be hallucinated.
3. **Honest uncertainty.** If the handwriting reading needed fuzzy corrections, a mismatch is reported as *"please re-check"* (warning), not as a confident error.
4. **Privacy by construction.** The app ships **without the INTERNET permission** (stripped from libraries in the manifest), so Android itself guarantees cheque data can't leave the app. `allowBackup=false`; cloud backup and device transfer are excluded. The trace also shows the app's measured network bytes. The document scanner and speech recogniser are Google system components running in their own processes; the trace labels which engine ran.
5. **Signature: presence only.** Pakka never claims to verify a signature.

## Status: what's real today vs roadmap

| Capability | v0.1 (this build) | Roadmap (Dec 16–20 and final) |
|---|---|---|
| Hindi/Hinglish/digit amount parsing incl. fractional idioms | ✅ tested | — |
| Indian-numbering amount-to-words | ✅ tested | — |
| Rule engine (words↔figures, 3-month validity, post-dated, payee, signature, intent check) | ✅ tested | Bank-specific rules, alteration detection |
| OCR of cheque fields | ✅ ML Kit Text Recognition v2 (bundled, on-device) | Gemma 4 E2B via LiteRT-LM to *verify* handwritten words against expected text |
| Speech | ✅ Android on-device recogniser where available, with an honest label in the trace | AI4Bharat IndicConformer via sherpa-onnx (guaranteed offline Hindi) |
| Camera guidance | ✅ frame-aligned field overlay + framed capture, torch control | Live homography tracking (OpenCV) so boxes stick to the paper |
| Instruments | ✅ CTS-2010 cheque | Pay-in and withdrawal slips |
| NPU | — | Qualcomm GenieX backend benchmarked against GPU on iQOO 16 |

## Build and run

Requirements: JDK 17+, Android SDK (compileSdk 37.1 is downloaded automatically by AGP).

```bash
./gradlew :app:testDebugUnitTest      # 22 unit tests: parsers, amount words, rule engine
./gradlew :app:assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Try it without a cheque: **Home → Try a sample cheque** runs bundled *specimen* cheques (fictitious bank, watermarked "SPECIMEN · NOT A VALID INSTRUMENT") through the same pipeline. Regenerate them with `python3 -I tools/generate_samples.py` (fonts: Caveat and Kalam, SIL OFL, downloaded to `tools/fonts/`).

## Project layout

```
app/src/main/java/app/pakka/
├── core/amount/     IndianAmountWords · HindiNumberParser · EnglishAmountParser · Fuzzy
├── core/cheque/     ChequeLayout (CTS-2010 zones) · ChequeRules · ChequeDateParser · models
├── vision/          ChequeReader (ML Kit OCR → fields, ink analysis) · ImageSource
├── voice/           VoiceInput (on-device-first ASR) · Speaker (Hindi TTS)
├── agent/           CheckAgent (perceive → read → parse → rules → explain) · Tracer · Vitals
└── ui/              Compose screens: Home · Fill (voice) · Camera guide · Checking · Result
```

## Team

Camera & AR · On-device AI & agent · Product, field research & pitch (lead)

---

*Pakka is a prototype. It assists people; it does not replace the bank's own checks.*
