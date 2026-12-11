# Sondy Voice Pack (`.sondyvoice`) 音色包协议规范 v1

**Sondy Voice Pack** 是 Sondy 开源版定义的开放、版本化、易读易编辑的音色配置标准，使用 UTF-8 编码的 JSON 格式，推荐文件扩展名为 **`.sondyvoice`**。

社区创作者可以为任意受支持的 TTS 服务商（如阿里云百炼千问、OpenAI TTS、Fish Audio 或兼容自定义接口）整理专属音色包并自由分享。

---

## 安全与隐私约束

`.sondyvoice` 文件**仅描述公开的音色元数据与演播参数**，严格遵守以下约束：
1. **绝不包含** API Key、Access Token 或任何身份凭据。
2. **绝不包含** 个人书库、小说正文或角色台词。
3. `previewUrl` 仅接受 `https://` 链接；导入校验时会自动忽略非 HTTPS 链接。

---

## 顶层结构（Schema v1）

```json
{
  "schemaVersion": 1,
  "format": "sondy.voicepack",
  "id": "community_wuxia_qwen_v1",
  "name": "古风武侠精选音色包",
  "version": "1.0.0",
  "author": "CommunityCreator",
  "description": "针对古风、武侠、仙侠小说优化的旁白与多角色音色组合。",
  "provider": "qwen",
  "compatibleModels": ["qwen-audio-3.0-tts-flash", "qwen-audio-3.0-tts-plus"],
  "locale": "zh-CN",
  "voices": [
    {
      "id": "narrator_male",
      "providerVoiceId": "qwen-audio-3.0-tts-flash-longlangjiluan",
      "name": "朗霁 · 沉稳男旁白",
      "category": "narrator_male",
      "gender": "male",
      "ageGroup": "青年",
      "tier": "narrator",
      "description": "【旁白】沉稳大气·有声阅读男旁白",
      "tags": ["男声", "旁白", "叙事", "沉稳大气"],
      "narratorEligible": true,
      "autoCastEligible": false,
      "previewUrl": "https://example.com/previews/narrator.wav",
      "params": {
        "speed": 1.0,
        "pitch": 1.0,
        "emotionStyle": null
      }
    }
  ]
}
```

---

## 字段说明

### 顶层对象

| 字段 | 类型 | 必填 | 说明 |
| :--- | :--- | :---: | :--- |
| `schemaVersion` | `Int` | 是 | 协议版本号，当前固定为 `1`。 |
| `format` | `String` | 是 | 格式标识，固定为 `"sondy.voicepack"`。 |
| `id` | `String` | 是 | 音色包唯一 ID（建议使用小写字母、数字和下划线）。不可与内置 ID（`builtin_qwen_default`、`builtin_openai_default`）冲突，导入冲突时客户端会自动分配新 ID。 |
| `name` | `String` | 是 | 音色包显示名称。 |
| `version` | `String` | 否 | 语义化版本号，默认 `"1.0.0"`。 |
| `author` | `String` | 否 | 创作者名称，默认 `"社区创作者"`。 |
| `description` | `String` | 否 | 音色包简介与适用题材说明。 |
| `provider` | `String` | 是 | 目标 TTS 供应商标识：`qwen`、`openai`、`fish` 或 `custom`。 |
| `compatibleModels` | `String[]` | 否 | 推荐兼容的模型名称列表（如 `["tts-1", "tts-1-hd"]`）。 |
| `locale` | `String` | 否 | 语言地区标识，默认 `"zh-CN"`。 |
| `voices` | `VoicePackEntry[]` | 是 | 音色条目数组，至少包含 1 个有效音色。 |

### 音色条目（`VoicePackEntry`）

| 字段 | 类型 | 必填 | 说明 |
| :--- | :--- | :---: | :--- |
| `id` | `String` | 是 | 音色在包内的唯一标识。 |
| `providerVoiceId` | `String` | 是 | 传给 TTS 供应商 API 的真实音色 ID（如 `longanfengyue`、`nova` 或 Fish Reference ID）。 |
| `name` | `String` | 是 | 在界面上展示的音色名称。 |
| `category` | `String` | 否 | 自动选角分类键（如 `male_lead_steady`、`female_lead_gentle`）。留空时默认使用 `id`。 |
| `gender` | `String` | 否 | 性别：`male`、`female` 或 `neutral`，默认 `"female"`。 |
| `ageGroup` | `String` | 否 | 年龄段：`儿童`、`少年`、`青年`、`中年`、`老年`，默认 `"青年"`。 |
| `tier` | `String` | 否 | 角色层级：`narrator`、`protagonist`、`supporting`、`minor`，默认 `"supporting"`。 |
| `description` | `String` | 否 | 声音气质与角色画像描述，会注入 LLM 自动选角提示词以提升匹配准确度。 |
| `tags` | `String[]` | 否 | 筛选标签（如 `["女声", "女主", "温柔"]`）。 |
| `narratorEligible` | `Boolean` | 否 | 是否适合作为全书旁白音色，默认 `false`。 |
| `autoCastEligible` | `Boolean` | 否 | 是否参与 LLM 多角色自动选角，默认 `true`。默认旁白建议设为 `false` 以避免主角与旁白撞声。 |
| `previewUrl` | `String?` | 否 | 公开的 `https://` 试听音频链接（支持 WAV/MP3）。留空时，若用户已配置 TTS 模型，客户端支持点击直接实时合成试听。 |
| `params` | `Object` | 否 | 可选演播参数：`speed`（`0.5`–`2.0`）、`pitch`（`0.5`–`2.0`）、`emotionStyle`（字符串或 `null`）。 |

---

## 在 Sondy 中使用

1. **导入**：打开 **工坊 → 音色与音色包 → 音色包 → 导入 .sondyvoice**，选择 `.sondyvoice` 或 `.json` 文件。
2. **制作与分享**：可在应用内新建音色包，或点击内置音色包的 **复制定制** 进行增删改，然后点击分享/导出按钮生成标准 `.sondyvoice` 文件。
