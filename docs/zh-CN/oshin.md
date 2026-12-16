# OShin

| 名称 | 内容 |
| --- | --- |
| 包名 | `com.suqi8.oshin` |
| 测试版本 | 17.0.3456 |
| 语言 | [English](../en-US/oshin.md) · 简体中文 |

## 屏蔽广告

- TopOn / AnyThink、云动 SaaS、SDM、mgmobi、华为 PPS 的自举 Provider（13 个，按包名前缀匹配）不再初始化。
- 自营轮播 banner：拉取与发布两条路径都停。
- 友盟：设备标识、UMConfigure/ZID 启动、MobclickAgent 事件停用。

## 信息伪装

| 开关 | 作用 |
| --- | --- |
| 设备码 | Dynamic：由 Widevine 段 + Android ID 派生。Override：填写的 24 位十六进制码 |
| Widevine ID | `MediaDrm` 的 `deviceUniqueId`，byte 与 string 两个入口 |
| Android ID | `Settings.Secure` 的 Android ID |
| MAC 地址 | 友盟设备 MAC |
| 设备名 | `Settings.Global` 的设备名 |
| 序列号 | 友盟设备序列号 |
| Coolapk 校验 | 宿主的酷安关注校验读取 |

- 文本项校验失败回落默认值。
- 宿主写入 `/data/system/oshin_sfglass_device` 跟随设备码开关。

## 功能移除

- 跳过首启向导：直接进主界面。
- 移除社群：社群页加载不出内容；脚本/规则的导入与分享失效。
- 移除 AI 助手：manifest 入口、磁贴、快捷方式、设置行的导航、悬浮球。

## 注意事项

- 每个开关独立、默认关闭。全关时不安装任何 hook。
- 切换后重启宿主。
- 设备码预览只读且是派生值；未改动的段标记为继承。
- AI 助手的设置行不变灰；点击不跳转。
