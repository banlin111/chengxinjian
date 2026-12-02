# 隔离测试机练习音频清单

2026-12-02 获取。三段均是 30 秒的演示剪辑，96 kbps 单声道 MP3，每件 360847 字节。源件保存在开发机 server/target/demo-audio，原片和成品的 SHA-256 如下。仅使用这三个成品名和摘要安装到隔离机。发布前核对全部字节、完整解码和听检记录。正式传播授权另向甲方取得。

| 成品与用途 | 作者、来源及许可 | 处理和摘要（原件 → 成品） |
| --- | --- | --- |
| swale.mp3 · 溪流 | Siddharth Patil（Ksd5）自行录制，CC0 1.0，无强制署名。[作品](https://commons.wikimedia.org/wiki/File:Swale.ogg) · [原件](https://upload.wikimedia.org/wikipedia/commons/8/84/Swale.ogg) · [许可](https://creativecommons.org/publicdomain/zero/1.0/) | 取前 30 秒并转码。b71def4798508e588229a5f801fefaed9ac51c5dbad224274123c92e6d183fff → d752f90f5ee89bfb6535460ae95acb474f1697ea2144bee7d5a5f10f4d34275f |
| rain.mp3 · 雨声 | ジダネ于 2007-04-04 自行录制，权利人在作品页声明全球公有领域，无强制署名。[作品与许可声明](https://commons.wikimedia.org/wiki/File:Rain.ogg) · [原件](https://upload.wikimedia.org/wikipedia/commons/3/3d/Rain.ogg) | 循环原始约 10 秒的录音，取 30 秒并转码。c34d12243125c28f09426c076019f8321b602347a8564c38be771cb997c1a152 → afc8ac644dffba84a7cedce2e6d0bcc8bf5a220eb870627d41763467e7360526 |
| breath.mp3 · 颂钵呼吸引导 | Respiration guidée 4-6，由 Clarté Mentale 编排。音乐 Deep Relaxation，Kevin MacLeod（incompetech.com），CC BY 4.0。颂钵录音来自 Freesound 的 steffcaffrey、dersinnsspace 和 itinerantmonk108（CC0）。在用户可见详情提供来源、署名、许可和修改说明。[作者与许可说明](https://www.contactapaisement-mental.fr/ressources-libres/) · [引导说明](https://www.contactapaisement-mental.fr/respiration-guidee/) · [原件](https://www.contactapaisement-mental.fr/audio/respiration-4-6-3-min.mp3) · [许可](https://creativecommons.org/licenses/by/4.0/) | 约 3 分钟无语言的高低钵音引导，取前 30 秒，末 1 秒淡出并转码。4090dbe47b2b619f2b67321c2274b313f5ff64375446545751d79d63e74a41c1 → 0be073e88f6d147735cb55d9f4d80322d405cf3eee1f0ff8658a36397e519c9b |

FFmpeg 7.1 逐条解码至结尾，测得溪流、雨声、引导的平均音量分别为 -30.1、-27.7、-20.1 dB，峰值为 -4.1、-3.9、-1.5 dB。MP3 封装报告时长 30.04 秒，含编码延迟。主观听检需单列结果。

2026-12-02 项目负责人在本次会话分别试听这三个成品，确认三段均可用于隔离测试演示。另已明确授权通过 SSH 导入这三个固定文件，以只读挂载和限时票据播放。

开发机测得溪流、雨声和呼吸引导的原件时长分别为 31.03 秒、10.33 秒和 202.03 秒。云机使用的 ffprobe 对雨声成品读出 29.994195 秒，对引导成品读出 30.000000 秒。导入器容许编解码器对 30 秒成品在 0.1 秒内的差异，同时逐字节匹配固定摘要、检查音轨数量和编码，并完整解码。
