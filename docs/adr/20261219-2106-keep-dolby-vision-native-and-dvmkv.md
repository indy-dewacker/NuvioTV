# Keep Dolby Vision native conversion and the dvmkv extractor

The roadmap planned to delete Dolby Vision native in R6. We keep it: it gives true DV on devices without a DV7 decoder (Fire TV, Xiaomi, Chromecast, some LG) for the DV7 remuxes AIOStreams returns. The vendored `dvmkv` Matroska extractor is generic (every MKV, DTS-HD MA/DTS:X detection, ASS subtitles) and stays regardless.

Rejected: delete native DV: DV7 files would fall back to HDR10 or show colour glitches on those devices, which costs more than the NDK build saves.
