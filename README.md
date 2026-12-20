<p align="center">
  <img src="docs/logo.png" width="420" alt="PicGrade logo">
</p>

# PicGrade

An Android app that cleans up, sorts and enhances your photo gallery with AI. Everything runs on the device: your photos are never sent to a server.

**[Read the technical report](docs/TECHNICAL_REPORT.md)** for the research, model design, training, results and known limitations.

## Features

- **Swipe to review:** left to delete, right to keep, up to enhance.
- **Classification:** finds notes, dark, overexposed, blurry and finger-covered photos. The Classify button handles 100 photos at a time, and the rest of the gallery is classified while the phone is charging and not in use.
- **Duplicates:** groups near-identical photos so you can choose which to delete.
- **Date filter:** browse the photos from any period.
- **×4 enhancement:** choose between a custom model and Real-ESRGAN, then compare before and after.
- **Light and dark themes,** in English and Spanish.

## How it works

```mermaid
flowchart LR
    G["Your gallery"] --> C["Classifier<br/>EfficientNetV2-L, 5 heads"]
    G --> D["Duplicate detector<br/>color and edge features"]
    G --> T["Date filter"]
    C --> F["Folders"]
    D --> F
    T --> F
    F --> S["Swipe review"]
    S -->|left| X["Delete"]
    S -->|right| K["Keep"]
    S -->|up| U["×4 enhancement"]
```

Built with Kotlin, Jetpack Compose, ONNX Runtime and WorkManager. The custom models were trained with PyTorch.

## Getting started

You need Android Studio, Android SDK 34, and a device or emulator running **Android 13 or later**.

1. Clone the repository:

   ```bash
   git clone https://github.com/SrBernuy/PicGrade-app.git
   ```

2. Download `my_model_embedded.onnx` (about 470 MB) from [Hugging Face](https://huggingface.co/SrBernuy/picgrade-classifier).

3. Copy it, without renaming it, to:

   ```text
   app/src/main/assets/my_model_embedded.onnx
   ```

4. Open the project in Android Studio and run it.

The classifier is hosted separately because it exceeds GitHub's file size limit. The app builds without it, but classification will not work.

> [!WARNING]
> PicGrade asks for access to the files on your device and really deletes photos. Back up your gallery before trying it.

## Models

| File | Purpose | Origin | Location |
|---|---|---|---|
| `my_model_embedded.onnx` | Classification | Custom, based on EfficientNetV2-L | [Hugging Face](https://huggingface.co/SrBernuy/picgrade-classifier) |
| `esrgan_lite.onnx` | Enhancement | Custom, based on RCAN | This repository |
| `realesr-general-x4v3.onnx` | Enhancement | [Real-ESRGAN](https://github.com/xinntao/Real-ESRGAN), distributed by Qualcomm | This repository |

## License

[PolyForm Noncommercial 1.0.0](LICENSE.md). You may use, modify and share the code and the custom models for **noncommercial purposes**, as long as you keep the license and the copyright notice. Commercial use is not allowed.

The source is public, but this is not an open source license as defined by the OSI, which does not allow restrictions on commercial use.

Third-party components keep their own licenses. See [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).
