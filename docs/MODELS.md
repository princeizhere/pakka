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

## NPU reader (snapdragon build only)

The Gemma repo has no prebuilt Snapdragon 8 Elite NPU file (its only Qualcomm build targets QCS8275), so
the NPU path uses **Qualcomm GenieX** instead. Build it with `./gradlew :app:assembleSnapdragonRelease`.

GenieX's own sample app lists `Qwen2.5-VL-7B-Instruct` compiled for SM8850 (Snapdragon 8 Elite Gen 5)
as its NPU vision-language model. Get the bundle from Qualcomm AI Hub on a laptop, then push it with a
manifest:

```sh
adb shell mkdir -p /sdcard/Android/data/app.pakka/files/models/npu
adb push <bundle files> /sdcard/Android/data/app.pakka/files/models/npu/
adb push pakka-npu.json /sdcard/Android/data/app.pakka/files/models/npu/
```

```json
{
  "name": "Qwen2.5-VL-7B (SM8850)",
  "runtime_id": "qairt",
  "compute_unit": "HTP0",
  "model_path": "<model file or folder, relative to this json>",
  "mmproj_path": "<vision encoder, if the bundle has one>"
}
```

Then, in **On-device AI lab**, switch on "Use the NPU reader for checks", and run the benchmark to compare
GPU, CPU and NPU on the same task.

**Not verified.** The exact bundle file names, and whether this bundle runs on the iQOO 16's chip, have not
been checked on a device. A llama.cpp GGUF VLM also works with `"runtime_id": "llama_cpp"` and
`"compute_unit": "GPU"` or `"CPU"`.

## IndicConformer Hindi: offline speech (P2)

See [SPEECH.md](SPEECH.md).
