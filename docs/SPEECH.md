# Offline Hindi speech

Pakka hears amounts like "saintalis hazaar aath sau pachaas" with no network. There are three recognisers,
tried in order. The agent trace names the one that ran.

| Order | Engine | Needs |
|---|---|---|
| 1 | AI4Bharat IndicConformer Hindi (CTC, int8) via sherpa-onnx 2.0.4, on the CPU | the model sideloaded (below) |
| 2 | The phone's on-device recogniser (Android 12+) | the phone's Hindi offline pack |
| 3 | The system recogniser, offline preferred | may need the network; Pakka has none, so it fails cleanly and asks the user to type |

## Install the IndicConformer model

| | |
|---|---|
| Files | `model.int8.onnx` (137,507,239 bytes), `tokens.txt` |
| Source | https://huggingface.co/daxpatel235/sherpa-onnx-indicconformer-hi-ctc-int8 |
| Original model | https://huggingface.co/ai4bharat/indicconformer_stt_hi_hybrid_ctc_rnnt_large (MIT, © AI4Bharat) |

This export was made by a third party (it is the Hindi model of the TrayTra app) and has few downloads.
**Check the SHA-256 checksums before you use it.** Its README says how it was converted, so you can redo
the conversion from AI4Bharat's checkpoint yourself.

```sh
mkdir indicconformer-hi && cd indicconformer-hi
base=https://huggingface.co/daxpatel235/sherpa-onnx-indicconformer-hi-ctc-int8/resolve/main
curl -LO $base/model.int8.onnx && curl -LO $base/tokens.txt
sha256sum model.int8.onnx tokens.txt
# expect 00da0b531b40ca5e85047d228be4737d3d2b2a7c3b02cb47b43c74a512a7db3e  model.int8.onnx
#        152e58dc9469feb8f74fb006245616ad7cd91b3f7a5ace72ec53f970db10c981  tokens.txt
cd .. && adb push indicconformer-hi /sdcard/Android/data/app.pakka/files/models/
```

Pakka uses any folder under `models/` that holds a `tokens.txt` and an `.onnx` file.

## How a spoken amount is handled

1. **Capture.** 16 kHz mono from the microphone. `Endpointer` measures the room's noise floor first, then ends the
   recording after 0.9 s of quiet following speech (or after 8 s at most). This logic is unit-tested.
2. **Recognise.** sherpa-onnx decodes to Devanagari text, for example "सैंतालीस हज़ार आठ सौ पचास".
3. **Constrain.** `HindiNumberParser` accepts only number words (Devanagari, Roman Hindi or English), with
   modifiers like saadhe, dedh, dhai, sawa and paune. Anything that isn't an amount is rejected; the
   recogniser can't invent a number.
4. **Read back.** Pakka says "₹47,850, ठीक है?" and the user confirms or corrects before anything is written.

## Acceptance test (pending a device)

Measure 50 spoken amounts from 5 voices in airplane mode. Target: at least 95% correct after step 3.
Record the results in [EVALUATION.md](EVALUATION.md).
