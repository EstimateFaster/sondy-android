# Sondy — 开源本地优先 AI 多角色有声书工坊

> **把小说，读给你听。**

Sondy 是一款**完全开源、免费、无需登录、本地优先**的原生 Android AI 多角色有声书生成工具。导入本地 TXT 小说后，应用利用你自行配置的语言模型（LLM）完成对话识别、情绪标注与自动选角，再调用语音模型（TTS）为旁白和每个角色赋予专属声线，最终在本地合成可离线播放与导出的高品质有声书。

---

## 核心特性

- **完全本地优先，无需账号**：无登录、无订阅、无云端服务器、无数据追踪；小说原文、书库索引、角色配置、封面与音频全部保存在设备本地。
- **自由接入模型服务**：LLM 与 TTS 相互独立，支持 DeepSeek、阿里云百炼（通义千问 / 千问语音）、OpenAI、硅基流动、Fish Audio、本地 Ollama 及任意 OpenAI 兼容接口；API 密钥经由 Android Keystore（AES-256-GCM）硬件级加密保存在本机。
- **开放音色生态（`.sondyvoice`）**：内置 54 款阿里云百炼千问精选有声书音色包与 OpenAI TTS 通用音色包；支持创建、复制、编辑音色包，试听音色，以及 `.sondyvoice` 文件的导入、导出与社区分享（分享文件绝不包含 API Key 或书库数据）。
- **透明逐句剧本工作台**：基于稀疏标注协议（Protocol V1）与跨章角色注册表，支持查看与修改任意台词的角色、情绪与文案，支持单句即时试听与角色音色锁定。
- **断点恢复与无损导出**：多章并发流水线调度，支持中断续传、单章重试；支持离线播放、倍速与睡眠定时，以及一键导出为带章节标记的 **M4B 有声书** 或 **MP3** 文件。
- **Resonance 纸墨阅读美学**：克制的纸墨色彩与排版、浅色/深色/跟随系统主题、流畅原生 Compose 动效。

---

## 安装教程

### 系统要求
- Android 12（API 31）及以上设备。

### 获取安装包
1. 前往本仓库的 [GitHub Releases](https://github.com/EstimateFaster/sondy-android/releases) 页面。
2. 下载最新版本的 `sondy-android-*-release.apk`（可对照同目录 `SHA256SUMS.txt` 校验文件完整性）。
3. 在 Android 设备上安装 APK 即可使用，无需注册或登录账号。

---

## 模型配置教程

Sondy 需要配置两个相互独立的模型能力（若仅使用「单人旁白朗读」模式，可只配置 TTS）：

1. **语言模型（LLM）**：负责分析章节对白、识别说话人与情绪、并依据当前音色包完成自动选角。
2. **语音模型（TTS）**：负责将分角色剧本合成为音频。

### 推荐组合（上手最快）

| 角色 | 推荐服务商 | 预置接口地址 | 推荐模型 |
| :--- | :--- | :--- | :--- |
| **LLM** | DeepSeek | `https://api.deepseek.com/v1` | `deepseek-chat` |
| **LLM** | 阿里云百炼（通义千问） | `https://dashscope.aliyuncs.com/compatible-mode/v1` | `qwen-plus` |
| **LLM** | 本地 Ollama | `http://localhost:11434/v1` | `qwen2.5:7b` |
| **TTS** | 阿里云百炼（千问语音） | `https://dashscope.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer` | `qwen-audio-3.0-tts-flash` |
| **TTS** | OpenAI TTS | `https://api.openai.com/v1` | `tts-1` |
| **TTS** | Fish Audio | `https://api.fish.audio/v1/tts` | `s1` |

### 配置步骤
1. 打开 Sondy，进入底部导航栏 **工坊 → 模型管理**（也可在首次使用引导中快速填写）。
2. 点击 **添加 LLM 配置**，选择预置服务商一键填充地址与模型名，填入你自己的 API Key，点击 **连接测试** 验证通过后保存。
3. 点击 **添加 TTS 配置**，选择对应语音服务商并填入 API Key，测试通过后保存。
4. 回到首页点击 **导入 TXT**，选择本地小说文件即可开始生成与听书。

> **安全说明**：远程接口强制要求 `https://` 且禁用重定向以防密钥泄露；仅本机 `http://localhost` / `http://127.0.0.1` 允许 HTTP。所有密钥仅保存在本机 Android Keystore 中。

---

## Sondy Voice Pack 音色包生态

Sondy 使用开放的 **`.sondyvoice`** JSON 文件格式描述音色目录，社区用户可自由整理、交换针对不同题材（仙侠、悬疑、都市、外语等）或不同 TTS 服务商的音色包。

- 完整协议文档与示例请阅读：[docs/VOICE_PACK_SPEC.md](docs/VOICE_PACK_SPEC.md)
- 在应用内进入 **工坊 → 音色与音色包 → 音色包**，即可切换、导入、新建、复制定制、导出或分享 `.sondyvoice` 文件。

---

## 工程结构与 CI 构建

```text
sondy-android/
├── app/              # Android Jetpack Compose UI、导航、播放器与 RealGenerationEngine
├── core-engine/      # 纯 Kotlin 稀疏标注编译器、角色注册表、音色包协议、TTS/LLM 客户端、MP3/M4B 处理
├── core-data/        # Room 本机书库、DataStore 偏好、Keystore 加密存储、TXT 导入器
├── core-network/     # 模型直连探测、GitHub Releases 更新检查
├── engine-contract/  # 生成引擎接口与状态机契约
└── docs/             # 音色包协议规范等开源文档
```

本项目通过 GitHub Actions 完成持续集成与正式签名包构建：
- `.github/workflows/ci.yml`：自动执行安全与卫生检查、全模块 JVM 单元测试、Android Lint 与 Debug APK 构建。
- `.github/workflows/release.yml`：通过 GitHub Secrets 签名证书构建正式 Release APK、执行 `apksigner` / `aapt2` 校验并输出 `SHA256SUMS.txt`。

---

## 开源协议与第三方致谢

本项目采用 **[GNU General Public License v3.0 (GPL-3.0)](LICENSE)** 开源协议发布。

本项目依赖的开源组件与字体清单见 [THIRD_PARTY_LICENSES.md](THIRD_PARTY_LICENSES.md)（也可在应用内 **关于 Sondy → 开源致谢** 查看）。
