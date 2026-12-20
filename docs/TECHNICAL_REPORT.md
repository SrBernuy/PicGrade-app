# PicGrade: technical report

On-device image classification and super-resolution for cleaning up a phone's photo gallery.

This report covers the research, design, training and evaluation behind PicGrade. Where the published app differs from the original design, the report describes what the code does.

**Contents**

1. [Problem](#1-problem)
2. [State of the art](#2-state-of-the-art)
3. [Requirements](#3-requirements)
4. [System design](#4-system-design)
5. [Image classifier](#5-image-classifier)
6. [Super-resolution](#6-super-resolution)
7. [Duplicate detection](#7-duplicate-detection)
8. [Testing](#8-testing)
9. [Discussion and known limitations](#9-discussion-and-known-limitations)
10. [Future work](#10-future-work)
11. [References](#11-references)
12. [Appendix: original figures](#12-appendix-original-figures)

## 1. Problem

Phone galleries fill up with duplicates, blurry or badly exposed shots, accidental photos and pictures of notes. They take up storage and bury the photos people want to keep. Sorting thousands of images by hand is slow enough that most people never do it.

Existing tools solve parts of the problem. Some remove duplicates, some flag poor-quality photos, and others enhance images, often by uploading them to a server. PicGrade combines these functions in one Android app with three constraints:

- **Private:** photos are processed on the phone and never uploaded.
- **Offline:** every feature works without a connection.
- **Quick to use:** reviewing a photo takes a single swipe.

The project does not propose a new family of models. Its contribution is integrating classification, super-resolution and gallery management on the device, and documenting what that takes in practice.

## 2. State of the art

### 2.1 On-device classification

**MobileNet** [1] made mobile vision practical by replacing standard convolutions with depthwise separable ones, which cut parameters and operations sharply. Later versions added inverted residual blocks and squeeze-and-excitation [2, 3].

**EfficientNet** [4] scales depth, width and input resolution together, reaching higher accuracy with fewer operations. Some of its components, such as the swish activation and squeeze-and-excitation, are awkward to run on mobile accelerators. **EfficientNet-Lite** [5] removes or replaces them to make quantization easier. **EfficientNetV2** [6] improves training speed and parameter efficiency.

Three techniques matter when moving these models to a phone:

- **Quantization** stores weights, and often activations, at lower precision. It shrinks the model and can speed up inference, usually with a small loss of accuracy.
- **Pruning** removes weights or filters that contribute little.
- **Monte Carlo Dropout** [7] keeps dropout active during inference. Running several passes gives a distribution of predictions, and its spread estimates the model's uncertainty.

### 2.2 Super-resolution

| Approach | Idea | Fit for mobile |
|---|---|---|
| SRCNN [8] | First widely used convolutional approach | Small, but works on an already enlarged image |
| FSRCNN [9] | Works at low resolution and enlarges at the end | Very good; limited detail |
| EDSR [10] | Deep residual network without batch normalization | Too large in its full version |
| DBPN [11] | Repeated up- and down-projection with error feedback | Demanding |
| RCAN [12] | Very deep residual network with channel attention | Demanding; smaller versions are possible |
| ESRGAN [13] | Adversarial training for realistic textures | Demanding |
| Real-ESRGAN [14] | Trained on synthetic degradations that imitate real photos | Good in its compact versions |
| Diffusion models [15] | Refine an image from noise over several steps | Costly, because each step is a full pass |

Networks trained with pixel losses tend to score well on PSNR but look soft. Adversarial and diffusion models produce more convincing texture, although they may invent detail. Work such as MobileDiffusion [16] reduces the number of diffusion steps, but compact convolutional networks remain the practical choice on most phones.

### 2.3 Gallery-cleaning apps

| App | Strengths | What it lacks |
|---|---|---|
| Gallery Doctor | Flags blurry, dark and similar photos | No enhancement |
| Gemini Photos | Groups similar photos, suggests the best one, and detects screenshots and notes | No enhancement |
| Remo Duplicate Photos Remover | Finds exact and similar duplicates | No quality assessment or enhancement |

These apps were reviewed in 2025. They show a preference for local processing, and for leaving the decision to delete with the user. None of them combined classification, enhancement and fast review.

## 3. Requirements

**Functional**

| Area | Requirement |
|---|---|
| Gallery | Request access and read the images on the device |
| Classification | Label notes, overexposed, dark, finger-covered and blurry photos |
| Duplicates | Group near-identical images |
| Dates | Filter images by date range |
| Review | Swipe left to delete, right to keep, and up to enhance |
| Enhancement | Offer two ×4 models, compare before and after, and save the result |
| Feedback | Show progress during long tasks and the space freed |
| Settings | Light and dark themes, Spanish and English, and a help section |

**Non-functional**

- All processing happens on the device and works offline.
- Long tasks run in the background without blocking the interface.
- Gestures and icons are understandable without instructions.
- The code is modular.

## 4. System design

```mermaid
flowchart TD
    UI["UI: Jetpack Compose<br/>Home · Folders · Upscaler"] --> VM["ViewModels and repository<br/>StateFlow, coroutines"]
    VM --> W["ImageProcessingWorker<br/>WorkManager"]
    VM --> D["DuplicateDetector"]
    VM --> U["ESRGANModel"]
    W --> C["PhotoClassifier"]
    C --> ORT["ONNX Runtime"]
    U --> ORT
    W --> MS["MediaStore"]
    D --> MS
    VM --> P["Local preferences<br/>DataStore, SharedPreferences"]
```

| Layer | Technology |
|---|---|
| Interface | Kotlin, Jetpack Compose, Material 3, Navigation Compose, Lottie |
| State | MVVM, StateFlow, coroutines |
| Background work | WorkManager |
| Images | MediaStore, Coil |
| Inference | ONNX Runtime |
| Training | Python, PyTorch |

The app targets Android 13 and later. It has three main screens:

- **Home** shows a stack of cards to review by swiping.
- **Folders** groups photos by category, duplicates or date. A folder can be sent to Home for review.
- **Upscaler** enhances one image and compares it with the original using a slider.

The interface went from paper sketches to digital mock-ups and then to the final implementation. People with different profiles gave feedback at each stage.

![Hand-drawn sketches of the Upscaling, Home and Folders screens](design-sketch.png)

*Paper sketch chosen for the first iteration.*

![Mock-ups of the upscaling, review and folder screens](design-mockup.png)

*Digital mock-up, generated with DALL·E 3 and used as a visual reference.*

![Three onboarding screens explaining swiping, categories and enhancement](app-onboarding.png)

*Onboarding in the final app, in Spanish.*

<p>
  <img src="app-folders.png" width="24%" alt="Folders screen before classifying">
  <img src="app-upscaler.png" width="24%" alt="Upscaler screen before choosing an image">
  <img src="app-menu.png" width="48%" alt="Side menu in the dark and light themes">
</p>

*Folders, Upscaler and the side menu in both themes.*

![Upscaler, Home and Folders screens](app-final-interface.jpg)

*The three main screens, in the dark and light themes.*

<p>
  <img src="app-home.jpg" width="24%" alt="Home screen with a photo of notes to review">
  <img src="app-swipe-delete.jpg" width="24%" alt="Swiping a photo left to delete it">
  <img src="app-swipe-keep.jpg" width="24%" alt="Swiping a photo right to keep it">
  <img src="app-swipe-enhance.jpg" width="24%" alt="Swiping a photo up to enhance it">
</p>

*Home, and the gestures to delete, keep and enhance.*

![Date filter without results and with 11 photos found](app-date-range.jpg)

*Date filter, with and without results.*

### Choosing a runtime

Training moved from TensorFlow to PyTorch early in the project. On the phone, the first integration used PyTorch Mobile and was later replaced by ONNX Runtime, which was easier to use, better documented and gave better results.

## 5. Image classifier

### 5.1 Task

The classifier detects five conditions. They are independent: a photo can be both dark and blurry. The model therefore has one binary head per condition instead of a single five-way output.

| Label in the code | Meaning |
|---|---|
| `Apuntes` | Notes or documents |
| `Brillo` | Overexposed or with strong glare |
| `Oscuro` | Too dark |
| `Dedo` | A finger covers part of the lens |
| `Borrosa` | Blurry |

### 5.2 Architecture

```mermaid
flowchart TD
    I["RGB image<br/>3 × 428 × 428"] --> B["EfficientNetV2-L<br/>pre-trained on ImageNet"]
    B --> F["1280 features"]
    F --> DR["Dropout, p = 0.2"]
    DR --> H1["Apuntes"]
    DR --> H2["Brillo"]
    DR --> H3["Oscuro"]
    DR --> H4["Dedo"]
    DR --> H5["Borrosa"]
```

Each head is a linear layer with two outputs: the condition and the background. The heads share the backbone, so adding a category costs very little.

### 5.3 Data

The dataset has 1,379 images, labelled by hand with a purpose-built tool.

| Label | Positive | Share |
|---|---:|---:|
| `Apuntes` | 209 | 15.2% |
| `Brillo` | 269 | 19.5% |
| `Oscuro` | 363 | 26.3% |
| `Dedo` | 138 | 10.0% |
| `Borrosa` | 400 | 29.0% |

The full dataset is not published because it includes personal photos. This is a small sample, with one image blurred for privacy:

![Grid of 20 sample images: notes, blurry, overexposed, finger-covered and dark photos](dataset-classifier-sample.jpg)

*From top to bottom: notes, then blurry, overexposed, finger-covered and dark photos.*

### 5.4 Training

| Setting | Value |
|---|---|
| Split | 80% training, 20% validation (275 images), fixed seed |
| Input size | 428 × 428 |
| Normalization | ImageNet mean and standard deviation |
| Augmentation | Horizontal and vertical flips, rotation up to 10°, color jitter |
| Loss | Focal loss [17], γ = 2, summed over the five heads |
| Class weights | Inverse frequency, capped at 12 |
| Sampling | Weighted, favoring images with rare labels |
| Optimizer | Adam |
| Selection | Epoch with the lowest validation loss |

Focal loss, class weights and weighted sampling all address the same issue: most images are background for any given label.

Smaller EfficientNetV2 backbones were also tried. The published model uses the L version and comes from a 15-epoch run:

| Epoch | Training loss | Validation loss |
|---:|---:|---:|
| 1 | 2.919 | 1.654 |
| 3 | 1.508 | 0.873 |
| 5 | 1.094 | 0.716 |
| 7 | 0.741 | 0.707 |
| 9 | 0.581 | 0.766 |
| **11** | **0.419** | **0.630** |
| 13 | 0.382 | 0.773 |
| 15 | 0.226 | 0.837 |

Validation loss is lowest at epoch 11 and then rises while training loss keeps falling, a sign of overfitting. The weights from epoch 11 were kept.

### 5.5 Results

For this report, the selected weights were evaluated again on the 275 validation images, without augmentation and with dropout disabled. A label counts as detected when its probability is at least 0.5.

| Label | Precision | Recall | F1 |
|---|---:|---:|---:|
| `Apuntes` | 0.977 | 1.000 | 0.988 |
| `Brillo` | 0.659 | 0.982 | 0.788 |
| `Oscuro` | 0.922 | 0.959 | 0.940 |
| `Dedo` | 0.592 | 0.967 | 0.734 |
| `Borrosa` | 0.872 | 0.919 | 0.895 |
| **Mean** | **0.804** | **0.965** | **0.869** |

Recall is high for every label. Errors are mostly false positives in `Brillo` and `Dedo`. This is a reasonable balance for an app that suggests photos to review, but not for one that deletes them automatically.

The app raises the thresholds to 0.80 for `Brillo` and 0.58 for the rest. With the same weights and preprocessing, mean F1 goes up to 0.899.

> [!IMPORTANT]
> The same validation set was used to choose the best epoch, and there is no separate test set. These figures are probably optimistic for photos from other people and devices.

The images below come from the desktop tool used to inspect predictions. `background` means that the condition was not detected.

![Photo with glare, classified as Brillo with 99.8% confidence](classifier-result-glare.jpg)

![Photo of notes and its classification](classifier-result-notes.jpg)

![Landscape partly covered by a finger and its classification](classifier-result-finger.jpg)

### 5.6 Deployment

The model is exported to ONNX in 32-bit floating point and takes about 470 MB. Quantized versions were produced during development, but the published file is not quantized.

For each image, the app:

1. Decodes it at the smallest size that is still at least 428 pixels on its short side, scales it to 428 × 428 and applies the ImageNet normalization.
2. Runs the model once and reads the five heads. The model is loaded once for the whole pass.
3. Applies softmax and the thresholds.
4. Keeps the most probable label. `Brillo` is chosen only when no other label passes its threshold.

Photos are processed in batches of two, starting with the most recent, and each result is saved as soon as it is ready:

- **Classify button:** handles up to 100 photos that have not been classified yet, and shows its progress.
- **Background:** every 15 minutes, while the phone is charging and idle, a task continues with the rest of the gallery and with new photos. Android stops it when the phone is picked up, and the next run continues where it left off.

Each run stops after eight minutes to stay within Android's limits for background work. Photos that cannot be read are marked as unclassified.

### 5.7 Effect of input normalization

Preparing this report brought up a mismatch: the original app did not apply the ImageNet normalization used in training. **This has since been fixed.** The comparison below uses the app's thresholds.

| Label | F1 with normalization | F1 without it (original app) |
|---|---:|---:|
| `Apuntes` | 0.988 | 0.944 |
| `Brillo` | 0.857 | 0.725 |
| `Oscuro` | 0.926 | 0.859 |
| `Dedo` | 0.812 | 0.807 |
| `Borrosa` | 0.910 | 0.748 |
| **Mean** | **0.899** | **0.817** |

Without normalization, the largest losses were extra false positives in `Brillo` and missed photos in `Borrosa`.

### 5.8 Checking the published file

The export left the random layers active, so the ONNX file gives slightly different results on each run. It was evaluated separately, with one run per image and the app's thresholds:

| Label | F1 with normalization | F1 without it |
|---|---:|---:|
| `Apuntes` | 1.000 | 0.944 |
| `Brillo` | 0.852 | 0.745 |
| `Oscuro` | 0.945 | 0.863 |
| `Dedo` | 0.778 | 0.842 |
| `Borrosa` | 0.918 | 0.744 |
| **Mean** | **0.899** | **0.827** |

The exported model matches the original on average, and the effect of normalization is confirmed. `Dedo` is the exception: it scores higher without normalization in this run, with only 30 positive images. These tests ran on a computer with the app's input size.

The corrected classification code was then run on an Android emulator with 40 validation images, eight per label, each with a single condition. It returned the expected label for 37 of them.

### 5.9 Inference speed

The original app ran the model five times per image, reading one head from each run, and loaded the model again for every image. Reading all the heads from a single run and reusing the loaded model gives the same accuracy in much less time:

| | Original | Current |
|---|---:|---:|
| Time per image on the emulator | about 8.5 s | about 1.3 s |
| Validation images with the expected result | 242 of 275 | 242 to 245 of 275 |

The range covers five repetitions, which differ because of the active random layers. Accuracy was measured on a computer with normalized input in both cases. Times come from an Android emulator and will be different on a phone; loading the model adds a few seconds at the start of each pass.

The original design averaged 30 passes to estimate uncertainty. The app does not do this: it uses a single prediction per label.

## 6. Super-resolution

The app offers two ×4 models: one trained for this project and one pre-trained.

### 6.1 DiffusionSR, the project's own model

DiffusionSR was designed as two networks built from residual channel attention blocks, following RCAN [12]:

```mermaid
flowchart TD
    LR["Low-resolution image"] --> UP["Upsampler<br/>4 groups × 5 blocks, 96 channels"]
    UP --> SR["×4 estimate"]
    SR --> N["Add noise"]
    N --> CAT["Concatenate with the estimate"]
    SR --> CAT
    CAT --> DEN["Denoiser<br/>same backbone, noise-level embedding"]
    DEN --> OUT["Refined image"]
```

- The **upsampler** enlarges the image in two ×2 steps. Each uses nearest-neighbor interpolation and a convolution.
- The **denoiser** receives the noisy estimate, the clean estimate and the noise level, and predicts the noise. A deterministic DDIM sampler [18] repeats this in 10 steps.

| Setting | Value |
|---|---|
| Data | 2,545 images from personal galleries and public datasets |
| Patches | 1024 × 1024 targets, reduced to 256 × 256 with bicubic interpolation |
| Losses | Charbonnier + 0.1 × VGG-19 perceptual [19] + 0.05 × noise prediction |
| Noise weighting | Based on signal-to-noise ratio, capped at 5 |
| Optimizer | Adam, learning rate 2·10⁻⁴, cosine schedule |
| Precision | Mixed, with gradient checkpointing |
| Epochs | 4 |

**Only the upsampler runs in the app.** The export script leaves out the denoiser and the sampler, so the published `esrgan_lite.onnx` enlarges the image in a single pass. It has 3.9 million parameters and takes 15.8 MB. Despite its file name, it is not an ESRGAN model.

![Grid of 20 sample images with varied scenes, objects and people](dataset-upscaler-sample.jpg)

*Sample of the training data.*

Training was limited by the hardware available, and its output does not reach the quality of the pre-trained model.

### 6.2 Real-ESRGAN General x4v3

The second option is the compact general-purpose Real-ESRGAN model [14] in the version distributed by Qualcomm [20]. It has 1.2 million parameters and takes 4.9 MB. It was trained on synthetic degradations that imitate real photos, so it handles noise and compression better than a model trained only with bicubic downscaling.

### 6.3 Deployment

Both models receive a fixed 128 × 128 input and produce a 512 × 512 output. This has an important consequence: the app reduces the **whole image** to 128 × 128, enlarges it to 512 × 512 with the model, and then stretches the result to four times the original size. Photos larger than 128 × 128 lose detail in the first step. Processing the image in overlapping tiles would fix this.

The project's own model was also trained on inputs between −1 and 1, while the app provides values between 0 and 1. The effect of this difference has not been measured.

No objective metrics, such as PSNR, SSIM or LPIPS, were recorded for either model. The comparison between them was visual.

![The same photo: original, enhanced with the professional model and enhanced with the project's own model](upscaler-comparison.jpg)

*Left to right: original, Real-ESRGAN (labelled "profesional") and the project's own model (labelled "propio").*

<p>
  <img src="app-upscaler-models.jpg" width="30%" alt="Choosing between the two enhancement models">
  <img src="app-upscaler-result.jpg" width="30%" alt="Before and after comparison with a slider">
</p>

*Choosing a model and comparing the result in the app.*

## 7. Duplicate detection

Finding duplicates does not use a neural network. Each image is reduced to a 64-pixel thumbnail and described with 40 values:

- **24 for color:** an 8-bin histogram per RGB channel.
- **16 for structure:** the average gradient in each cell of a 4 × 4 grid.

Two images are grouped when the cosine similarity of their descriptors is at least 0.999. The high threshold favors missing a duplicate over suggesting that someone delete a different photo.

Descriptors are computed in parallel, but every pair is compared, so the cost grows with the square of the number of images. Very large galleries would need an index or a first filter.

<img src="app-duplicates.jpg" width="30%" alt="Duplicates screen with a group of two similar photos">

*A group of similar images in the app.*

## 8. Testing

Three end-to-end tests covered the main flows:

| Test | Flow | Result |
|---|---|---|
| 1 | Classify images and browse the resulting folders | Passed |
| 2 | Send a folder to Home and delete a photo by swiping left | Passed |
| 3 | Change language and theme, open the help, and check the space freed | Passed |

![Folders before, during and after classification](app-classification-flow.jpg)

*Test 1: before, during and after classification.*

The app was tried on physical phones and emulators with different screen sizes, including a foldable. Several people also used it to check that the gestures and navigation were clear.

These were manual functional tests. Inference time, memory and battery use were not measured systematically.

## 9. Discussion and known limitations

**What worked.** Running everything locally is feasible on current phones, and it removes the privacy problem instead of managing it. A shared backbone with independent heads suits photos with several defects at once. Swiping turned a tedious task into a quick one, according to the people who tried it.

**What limits the current version:**

| Limitation | Effect | Possible solution |
|---|---|---|
| The classifier takes about 470 MB | Very large app | Quantize, or distill into a smaller backbone |
| Enhancement reduces the image to 128 × 128 | Detail is lost in larger photos | Process in overlapping tiles |
| There is no independent test set | Accuracy on other people's photos is unknown | Collect a test set from other devices |
| Enhancement was only compared visually | Quality cannot be stated objectively | Measure PSNR, SSIM and LPIPS |

**Main lesson.** Getting a model to run on a phone was relatively easy. Keeping it equivalent to the one that was trained was harder: preprocessing, value ranges, random layers and input size can all change during deployment without causing a visible error. Comparing the exported model with the original on the same images should be part of the process.

## 10. Future work

- Fix the remaining differences between training and deployment described above.
- Reduce the classifier's size and, with it, its loading time.
- Process the full gallery and allow deleting in bulk.
- Add categories and calibrate the thresholds with more varied data.
- Export the complete DiffusionSR model and measure whether the denoiser justifies its cost.
- Learn each person's preferences locally to order the suggestions.
- Bring the app to iOS.

## 11. References

1. Howard et al. *MobileNets: Efficient Convolutional Neural Networks for Mobile Vision Applications*. 2017. [arXiv:1704.04861](https://arxiv.org/abs/1704.04861)
2. Sandler et al. *MobileNetV2: Inverted Residuals and Linear Bottlenecks*. 2018. [arXiv:1801.04381](https://arxiv.org/abs/1801.04381)
3. Howard et al. *Searching for MobileNetV3*. 2019. [arXiv:1905.02244](https://arxiv.org/abs/1905.02244)
4. Tan and Le. *EfficientNet: Rethinking Model Scaling for Convolutional Neural Networks*. 2019. [arXiv:1905.11946](https://arxiv.org/abs/1905.11946)
5. Liu. *Higher accuracy on vision models with EfficientNet-Lite*. TensorFlow Blog, 2020. [Link](https://blog.tensorflow.org/2020/03/higher-accuracy-on-vision-models-with-efficientnet-lite.html)
6. Tan and Le. *EfficientNetV2: Smaller Models and Faster Training*. 2021. [arXiv:2104.00298](https://arxiv.org/abs/2104.00298)
7. Gal and Ghahramani. *Dropout as a Bayesian Approximation: Representing Model Uncertainty in Deep Learning*. 2016. [arXiv:1506.02142](https://arxiv.org/abs/1506.02142)
8. Dong et al. *Image Super-Resolution Using Deep Convolutional Networks*. 2015. [arXiv:1501.00092](https://arxiv.org/abs/1501.00092)
9. Dong, Loy and Tang. *Accelerating the Super-Resolution Convolutional Neural Network*. 2016. [arXiv:1608.00367](https://arxiv.org/abs/1608.00367)
10. Lim et al. *Enhanced Deep Residual Networks for Single Image Super-Resolution*. 2017. [arXiv:1707.02921](https://arxiv.org/abs/1707.02921)
11. Haris, Shakhnarovich and Ukita. *Deep Back-Projection Networks For Super-Resolution*. 2018. [arXiv:1803.02735](https://arxiv.org/abs/1803.02735)
12. Zhang et al. *Image Super-Resolution Using Very Deep Residual Channel Attention Networks*. 2018. [arXiv:1807.02758](https://arxiv.org/abs/1807.02758)
13. Wang et al. *ESRGAN: Enhanced Super-Resolution Generative Adversarial Networks*. 2018. [arXiv:1809.00219](https://arxiv.org/abs/1809.00219)
14. Wang et al. *Real-ESRGAN: Training Real-World Blind Super-Resolution with Pure Synthetic Data*. 2021. [arXiv:2107.10833](https://arxiv.org/abs/2107.10833)
15. Moser et al. *Diffusion Models, Image Super-Resolution And Everything: A Survey*. 2024. [arXiv:2401.00736](https://arxiv.org/abs/2401.00736)
16. Zhao et al. *MobileDiffusion: Instant Text-to-Image Generation on Mobile Devices*. 2023. [arXiv:2311.16567](https://arxiv.org/abs/2311.16567)
17. Lin et al. *Focal Loss for Dense Object Detection*. 2017. [arXiv:1708.02002](https://arxiv.org/abs/1708.02002)
18. Song, Meng and Ermon. *Denoising Diffusion Implicit Models*. 2020. [arXiv:2010.02502](https://arxiv.org/abs/2010.02502)
19. Simonyan and Zisserman. *Very Deep Convolutional Networks for Large-Scale Image Recognition*. 2014. [arXiv:1409.1556](https://arxiv.org/abs/1409.1556)
20. Qualcomm. *Real-ESRGAN-General-x4v3*. [Hugging Face](https://huggingface.co/qualcomm/Real-ESRGAN-General-x4v3)

## 12. Appendix: original figures

These figures from the original project documentation are in Spanish.

![Gantt chart of the project, from January to May](project-timeline.jpg)

*Project timeline.*

![Use case diagram](use-cases-es.jpg)

*Use cases.*

![Classifier architecture diagram](classifier-architecture-es.jpg)

*Classifier architecture. Section 5 describes how the app uses it.*

![DiffusionSR architecture diagram](upscaler-architecture-es.jpg)

*Complete DiffusionSR design. The app uses only the upsampler, as section 6.1 explains.*
