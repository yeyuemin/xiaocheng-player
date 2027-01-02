# 2.0.0 源码说明

本目录为小橙播放器 2.0.0 相对上游的改动文件快照（UTF-8 文本文件），更新于 2027-01-02（含在线更新预改）。

- 上游：https://github.com/hjdhnx/Koreplay ，基线为 v2.0.0-b46（commit `a70c8f199a2ea062754540bca862da25fcf7f7fe`）
- 许可：AGPL-3.0，见同目录 `LICENSE` 与 `NOTICE`
- 改动要点：应用名/包名/主题与图标、底栏与点播页玻璃圆钮、筛选下拉、分类胶囊自适应、底栏液态玻璃、自建插件市场源、seed 7 插件、演员库页内播放（VpmInlinePlayerView/InlinePlayer）、电视未装 IJK 回退 EXO、删免责声明/开源来信/更新日志/贡献者/全部分类/满 888 解锁框、在线更新（AppUpdate.kt，查本仓库 Release，确认才下载，校验包名/版本/签名）
- 构建记录见 `BUILD-XIAOCHENG.md`（含本地路径与命令，仅供参考）
- 上游删除的文件（快照推送无法删除远端旧文件，如仓库中仍有旧快照残留以本说明为准）：免责声明、开源来信、更新日志、贡献者、CategorySheet、OpenSourceStar、XWalkUtils 等
- 二进制/大文件不在快照内：图标 PNG（含黑夜套）、.aar/.so/.jar、插件包、APK 产物、完整上游源码请见上游仓库与 Releases
- 本仓库不含签名密钥（keystore.properties 不入库，代码中仅引用文件名）、令牌、用户订阅链接/源地址、收藏/历史等个人数据；订阅由用户自行填写
