# Pakka — catch the mistake on paper before the bank does

**पर्ची हो या चेक, बैंक से पहले पक्का करो।**
An Android app that helps people **fill** cheques and bank slips themselves, by voice in Hindi, and **checks** them before they reach the bank, so they don't have to hand their paper to a stranger. All processing runs on the phone, works offline, and nothing leaves the device.

> iQOO Builders Cup 2026 · India Edition · Track: **FinTech & Commerce** · Team **Winner#1**

| Home | Say the amount | Write in the lit box | A mistake caught | Assisted mode |
|:-:|:-:|:-:|:-:|:-:|
| <img src="docs/screens/home.jpg" width="160" alt="Home screen"> | <img src="docs/screens/fill.jpg" width="160" alt="Saying the amount in Hindi"> | <img src="docs/screens/guide.jpg" width="160" alt="Camera guide over the cheque"> | <img src="docs/screens/mistake.jpg" width="160" alt="Words and figures differ"> | <img src="docs/screens/assisted.jpg" width="160" alt="Assisted mode for Bank Mitras"> |

<sub>Real screens from the app on a Samsung Galaxy A36, in Hindi, the language it starts in; the switch at the top turns every screen and the voice to English. Pakka's specimen cheque (fictitious bank, dummy names).</sub>

## Try it in two minutes

1. Install the APK (Android 10 or newer, 64-bit). Android asks you to allow an app from outside the Play Store. Turn on airplane mode if you like: nothing needs the network.
2. Pakka opens in Hindi. Tap **English** at the top right to switch every screen and the voice.
3. **A mistake caught:** tap the sample **Words ≠ figures**. Pakka stamps it, explains the problem and reads it aloud. Scroll to *How it was checked*: the time on this phone, **0 B sent or received**, and every step it took.
4. **Fill a cheque:** say or type an amount (say 47850) and a payee, and Pakka shows what goes in each box. On a printed cheque, the camera draws the boxes on the paper itself. `tools/generate_samples.py` makes blank specimen cheques to print.
5. **Slips:** *Bank slips → Try a sample slip*. Save account 30124567890 in *My details* first (the phone needs a screen lock) to see two swapped digits caught.
6. Under *More*: **Assisted mode** for Bank Mitras, and the **On-device AI lab**, which measures speed, temperature and accuracy on your phone.

---

## Why

- India cleared **~57 crore cheques worth ₹71 lakh crore in 2025** ([RBI Payment System Report, Dec 2025](https://www.rbi.org.in/Scripts/PublicationsView.aspx?id=23813)).
- On a CTS cheque, **no correction is allowed except the date**; a wrong amount or payee means a fresh leaf ([RBI FAQ on cheque clearing](https://www.rbi.org.in/scripts/FS_FAQs.aspx?Id=175)).
- **"Amount in words and figures differ"** is a standard return reason ([SBI](https://sbi.bank.in/en/web/customer-care/reason-for-return), [RBI return memo](https://website.rbi.org.in/documents/87730/39016390/140611AA_D.pdf)).
- India has the world's highest share of inactive bank accounts: **35% of account owners**, and **3 in 10 of them say they aren't comfortable using the account by themselves** (World Bank Global Findex, 2021 survey, [via CGAP](https://www.cgap.org/blog/reading-findex-with-consumer-protection-lens)). About **3 in 10 women in rural India can't read or write** (PLFS 2023-24, age 7+, [MoSPI](https://mospi.gov.in/sites/default/files/press_release/Press_note_AR_PLFS_2023_24_22092024.pdf)).
- So people ask someone at the bank to fill their paper, and some of those helpers cheat. In Satna (MP), a man "helping" elderly customers fill cheques got them to sign extra leaves and later withdrew their money ([Patrika, Dec 2019](https://www.patrika.com/satna-news/he-used-to-cheat-the-sign-on-the-check-then-used-to-withdraw-thousand-5571328)). Field reports document more fraud built on the same dependence ([IDR](https://idronline.org/ground-up-stories/trapped-by-biometrics-the-rise-of-banking-scams-in-rajasthan/)).
- RBI allows cheques in Hindi, English or a regional language ([RBI](https://www.rbi.org.in/Scripts/BS_ViewMasCirculardetails.aspx?id=7420)), but the words and figures must match and nothing except the date may be corrected. Getting it right the first time is the hard part.

Translation apps don't check paper. Voice form-fillers fill *digital* forms. Banking apps check digital payments. **Nothing checks the physical cheque or slip before the bank does.**

## Who it's for, and how it reaches them

FinTech & Commerce asks for financial inclusion built for how India actually transacts. Pakka is for people who have a bank account but can't comfortably fill its paper: older customers, first-time Jan Dhan account holders (46 crore of the 59 crore accounts are in rural and semi-urban India, [PIB, Aug 2026](https://static.pib.gov.in/WriteReadData/specificdocs/documents/2026/aug/doc_9716_20260827_14055201.pdf)), and Hindi-first shopkeepers who receive cheques.

Many of them won't search an app store, so Pakka is built to travel with people they already trust:

| Channel | How Pakka is used |
|---|---|
| Bank Mitras (Business Correspondents), 17 lakh+ reaching 99.9% of villages ([PIB, Aug 2026](https://static.pib.gov.in/WriteReadData/specificdocs/documents/2026/aug/doc2026812951901.pdf)) | **Assisted mode** on the Mitra's phone: a customer queue, a customer-facing view and a tamper-evident log |
| Bank branches, CSCs, self-help groups | A shared phone or tablet at the slip desk, instead of asking the guard |
| Family | A son or daughter installs it for a parent; results can be sent back to them |
| Phone makers | Pre-installed on phones sold in smaller towns |

It is designed for those places: offline (no network needed), voice-first (no reading needed), and private (the account number never leaves the phone). It is free for people; banks, banking agents and phone makers would pay to cut returned paper and fraud.

## What it does

| Mode | Flow |
|---|---|
| **Fill (चेक भरें)** | Say the amount in Hindi (*"saintalis hazaar aath sau pachaas"*). Pakka parses it, reads it back ("₹47,850, ठीक है?") and asks for the payee. Point the camera at the cheque: Pakka finds the paper and draws each field **on the paper itself**, tilting and moving with it, with exactly what to write. Capture it, and Pakka checks the paper against what you said. |
| **Check (चेक जाँचें)** | Scan any filled cheque, your own or one you received (ML Kit Document Scanner, the in-app camera, or the gallery). Pakka reads it and applies the bank's rules: **words vs figures**, **stale (> 3 months) or post-dated date**, **empty payee**, **missing signature**. Each finding is explained on screen and spoken aloud. |
| **Slips (पर्ची)** | Cash deposit and withdrawal slips: Fill by voice, then check **every digit of the account number** against your details (kept encrypted, unlocked by fingerprint or screen lock), the amount, today's date, and the PAN rule for cash deposits above ₹50,000. |
| **हिंदी / English** | One switch on the home screen. Pakka starts in Hindi; every screen, the voice and the shared result follow the chosen language, one at a time. |
| **Assisted mode** | For BC agents and CSC operators: a customer queue, a large customer-facing view, and a **hash-chained audit log** of every check (no images, no account numbers). |
| **Send to family** | Share the result as text through any app the person picks (WhatsApp, SMS), with account numbers masked to the last four digits. Pakka itself sends nothing. |
| **Blank-signature warning** | Home screen and the signature step of every fill guide: never sign a blank cheque or slip, whoever asks. Most "helper" fraud at the bank starts there. |
| **Agent trace** | Every step shows its engine and wall-clock time, plus model tokens and speed, battery temperature, thermal status and the **bytes the app used on the network** during the check, measured with `TrafficStats`. |
| **On-device AI lab** | Runs the same reading task on every engine the phone has (ML Kit OCR always; Gemma on GPU and CPU, and the NPU model, when installed) and records latency, tokens/s, battery and temperature. Also runs the accuracy evaluation over the bundled samples and any labelled photos you add. |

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
      EXPL[Hindi or English explanations]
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

Everything below is implemented and builds. Its logic has 89 unit tests, and 11 more tests run on a device. Ten of them run the real pipeline (OCR on the five bundled specimens, paper tracking on rendered photos, and an empty frame) and pass on a Samsung Galaxy A36 (Android 17), where a sample check takes about half a second. In the app's own AI lab on the same phone, all 3 bundled cheques came out right on every field (median 129 ms per check), and OCR of the words line took a median 37 ms. The eleventh, for the bundled voice, has not run on a phone yet. **Real handwriting, voice and the optional models have not been measured yet**; numbers go in [docs/EVALUATION.md](docs/EVALUATION.md) only once measured.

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
| Send to family, masked text | ✅ unit-tested; the share sheet opens with the masked result on a Galaxy A36 | — |
| Hindi / English switch: one language per screen and in the voice; English lines through the same voice | ✅ unit-tested; 5 English app lines transcribed back correctly by Whisper (laptop) | both languages checked screen by screen on a Galaxy A36, and the English voice plays there |
| Bundled Hindi voice (Supertonic 3), numbers spoken as Hindi words | ✅ unit-tested; every amount, date and account digit in 18 app lines transcribed back correctly by a Hindi speech recogniser (laptop) | plays on a Galaxy A36, where the app still opens in about 0.4 s; the device speed test is written but not yet run |

## Known limits

- **Real handwriting isn't measured yet.** The bundled specimens all pass; accuracy on people's own cheques will be published in [docs/EVALUATION.md](docs/EVALUATION.md) once measured, including the misses. When a reading is unsure, Pakka asks you to re-check rather than guess.
- **Slips use Pakka's own generic layout.** Real slips differ by bank, so per-bank layouts need real slips.
- **Signature: presence only.** Pakka never says whether a signature is genuine.
- **Voice entry** uses the phone's speech recogniser, which needs its offline Hindi or English pack for airplane mode, or the sideloaded IndicConformer model. Typing always works.
- **The Gemma second reader is optional** (2.5 GB, too big for the APK). Without it the trace says "OCR only".
- **Two languages so far**, Hindi and English.

## Build and run

Requirements: JDK 17+, Android SDK (compileSdk 37.1 is downloaded automatically by AGP).

```bash
tools/fetch_voice.sh                           # once: Pakka's Hindi voice, 128 MB, checksum-verified
./gradlew :app:testStandardDebugUnitTest      # 89 unit tests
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
the phone's own Hindi voice instead. With English chosen, the same voice speaks English, and `EnglishSpeech`
turns numbers into English words the same way.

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
├── core/voice/      Endpointer · HindiSpeech, EnglishSpeech (numbers and dates into spoken words)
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
| Anek, Kalam and Caveat fonts | SIL Open Font License 1.1 |
| Material Symbols icon paths | Apache-2.0 |

## Future work

Cheques and slips are where Pakka starts. The plan, in order:

1. **NPU on the iQOO 16.** Run the Gemma second reader on the phone's NPU (the GenieX backend is written), and publish speed, heat and battery against GPU and CPU.
2. **A vision model that finds the fields on any form.** A small on-device detector for amount, date, account boxes, name, signature and PAN, trained on synthetic forms, so new layouts work without hand-made templates: account opening, KYC, pension and government scheme forms.
3. **Say what you want, Pakka fills the slip.** "मेरे बेटे के खाते में पाँच हज़ार जमा करना है" becomes a deposit slip with every box planned. The model only extracts intent and slots; the amount still comes from the tested parser.
4. **More Indian languages.** IndicConformer already covers all 22 scheduled languages; each new language needs number words, a parser and translated screens, all in tested code. Marathi or Bengali first.
5. **Real handwriting and real slips.** Measure accuracy on consented, real cheques and slips, publish the numbers including the bad ones, and add per-bank slip layouts.
6. **Cheques you receive.** For shopkeepers: flag signs of overwriting in the amount, and show the details needed for the bank's Positive Pay check on cheques of ₹50,000 and above.
7. **Pilots.** With Bank Mitras and a CSC, measuring how often paper is returned or a stranger's help is needed, before and after.

## Team Winner#1

Lakshya Bagani (lead) · Gaurav Kumar Singh · Prince Kumar

Work areas: camera and AR guide · on-device AI and the checking agent · product, field research and pitch

---

*Pakka is a prototype. It assists people; it does not replace the bank's own checks.*
