# On-device models

Pakka has no INTERNET permission, so it never downloads anything. Every model below is optional.
Without one, the matching feature falls back to the built-in path, and the agent trace says so.

All models go in the app's own sideload folder:

```sh
adb shell mkdir -p /sdcard/Android/data/app.pakka/files/models
```

## Gemma 4 E2B: second reader for the amount in words (P1)

| | |
|---|---|
| File | `gemma-4-E2B-it.litertlm` (2.48 GB) |
| Source | https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm |
| Licence | Apache-2.0 |
| Runtime | LiteRT-LM 0.20.1 (`com.google.ai.edge.litertlm:litertlm-android`) |

```sh
# on a laptop
curl -L -o gemma-4-E2B-it.litertlm \
  https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/gemma-4-E2B-it.litertlm
adb push gemma-4-E2B-it.litertlm /sdcard/Android/data/app.pakka/files/models/
```

### How it is used

- The model loads on the first check and stays warm for the session. It tries GPU first and falls back to CPU.
- It gets a crop of the "Rupees" line and is asked for a **blind** transcription. It is never shown the figures or the amount the user said, so it can't just agree with them.
- Its text goes through the same deterministic parser as the OCR text (`WordsFusion`):
  - both readers agree: high confidence
  - only one reader has a value: that reading is used, with its own confidence
  - they disagree: `WORDS_READERS_DISAGREE`, a warning to re-check the words line (never a confident error)
- The model never writes the amount in words and never decides the verdict.

### Not available yet

- **Snapdragon NPU through LiteRT-LM.** The model repo has no prebuilt Snapdragon 8 Elite NPU file; the only Qualcomm build targets QCS8275. The NPU route for the iQOO 16 is Qualcomm GenieX (P5).

## IndicConformer Hindi: offline speech (P2)

See [SPEECH.md](SPEECH.md).
