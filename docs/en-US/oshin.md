# OShin

| Name | Contents |
| --- | --- |
| Package | `com.suqi8.oshin` |
| Tested version | 17.0.3456 |
| Language | English · [简体中文](../zh-CN/oshin.md) |

## Block Ad Injection

- Bootstrap providers of TopOn / AnyThink, Yd SaaS, SDM, mgmobi, Huawei PPS (13, matched by package prefix) never initialise.
- Carousel banner: fetch and publish both stopped.
- Umeng: device identifiers, UMConfigure/ZID startup, MobclickAgent events stopped.

## Information Disguise

| Switch | Effect |
| --- | --- |
| Device code | Dynamic: derived from the Widevine segment + Android ID. Override: 24-hex code you provide |
| Widevine ID | `MediaDrm` `deviceUniqueId`, byte and string getters |
| Android ID | `Settings.Secure` Android ID |
| MAC address | Umeng device MAC |
| Device name | `Settings.Global` device name |
| Serial number | Umeng device serial |
| Coolapk verification | Host's Coolapk follow-verification reads |

- Text fields validate; an invalid value falls back to the default.
- The host's `/data/system/oshin_sfglass_device` write follows Device code.

## Feature Removal

- Skip first-run setup: starts on the main screen.
- Remove community: community page loads nothing; script/rule import and share stop.
- Remove AI assistant: manifest entries, tile, shortcuts, settings-row navigation, floating bubble.

## Notes

- Every switch is independent and off by default. All-off installs no hooks.
- Restart the host after switching.
- Device code preview is read-only and derived; an untouched segment is marked inherited.
- AI settings rows are not greyed out; clicks do not navigate.
