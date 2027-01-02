# 小橙播放器（Koreplay 底座）构建记录

- 变体：**UniversalRelease + seed 插件**（照鲸落 fork-arm64.yml）。Debug 变体没有 seed 包、插件管理为空，不要再用。
- seed 插件：ui,media3,java,quickjs,python（v1.0.44），APK 内 `assets/koreplay/seed/<id>-arm64-v8a.koreplugin`，首启 CapabilityBootstrap.seedBundledPlugins 自动预装。
- 已删弹窗：免责声明（Disclaimer.kt/DisclaimerGate.kt/DisclaimerViews.kt 及设置菜单项）、开源来信（OpenSourceEnvelopeDialog.kt 及自动弹出/关于页入口）。LICENSE/NOTICE/关于页署名保留。
- 前置：relay.py 中继在跑（::1:18080）；SDK platform-37；Python 3.10 在 ~/workspace/tools/python310；jsonpath wheel 在 build/pywheels；cling/seamless 本地仓库 ~/workspace/tools/local-maven（init 脚本 /tmp/local-maven.init.gradle）；keystore.properties 指向小橙固定签名（gitignored，勿外发）；build/fork-versions.json 按 fork-arm64.yml 生成（host/seed 1.0.44，市场插件读 fork-plugin-versions.json）。
- 内存：6GB 上限，R8 易 OOM，Gradle 堆 -Xmx3g、Kotlin daemon -Xmx1g、--max-workers=1；必须 LANG=C.UTF-8 否则中文文件名（模板.js）哈希失败。

```bash
cd ~/workspace/Koreplay
export JAVA_HOME=~/workspace/tools/jdk24 ANDROID_HOME=~/workspace/tools/android-sdk \
  GRADLE_USER_HOME=~/workspace/tools/gradle-home OPENSHIFT_X_IP=::1 \
  SOURCE_DATE_EPOCH=0 PYTHONHASHSEED=0 LANG=C.UTF-8 LC_ALL=C.UTF-8
~/workspace/tools/gradle-9.6.0/bin/gradle :app-mobile:assembleUniversalRelease \
  -I /tmp/local-maven.init.gradle \
  -PmobileReleaseVersionFile=$HOME/workspace/Koreplay/build/fork-versions.json \
  -PpythonExe=$HOME/workspace/tools/python310/bin/python3.10 \
  -PpyWheelDir=$HOME/workspace/Koreplay/build/pywheels \
  -PkoreplayArm64Only=1 -PkoreplayApplicationId=com.dsplayer.ds_player \
  -PkoreplayDeepLinkScheme=koreplay \
  -PkoreplaySeedPlugins=ui,media3,java,quickjs,python,node,nodeprojects \
  -PmobileVersionCode=<大于上一交付版> \
  -Djavax.net.ssl.trustStore=$HOME/workspace/tools/gradle-home/cacerts \
  -Djavax.net.ssl.trustStorePassword=changeit -Dfile.encoding=UTF-8 \
  -Dorg.gradle.jvmargs="-Xmx3g -XX:MaxMetaspaceSize=512m -Dfile.encoding=UTF-8" \
  -Dkotlin.daemon.jvm.options="-Xmx1g" --max-workers=1
# 产物 app-mobile/build/outputs/apk/universal/release/Koreplay_Mobile_release-universal.apk
# 核对：unzip -l 查 assets/koreplay/seed/ 五个 .koreplugin；aapt 查包名/版本；apksigner 查证书 40708f63…17cc0
```

init 脚本：
```groovy
gradle.beforeProject { project ->
    project.repositories.maven { url = uri('/home/hatch/workspace/tools/local-maven') }
    project.buildscript.repositories.maven { url = uri('/home/hatch/workspace/tools/local-maven') }
}
```
- 2026-12-31 二改 UI：默认跟随系统+壁纸取色开+珊瑚橙暖色护眼（奶油暖白/暖黑灰，tint 0.35，一次性迁移 xiaochengWarmDefaultsV1 覆盖升级生效一次）；「关于小橙播放器」；底栏点播/电视/短剧/设置，经典底栏收窄玻璃胶囊+选中放大+珊瑚橙贴合高亮。versionCode 2000002。
- 2026-12-31 底栏/配色/图标定版：根因是 seed 插件同版本不覆盖（CapabilityBootstrap 已装>=seed 跳过），ui 插件升 1.0.45（build/fork-versions.json 仅 ui，其余 1.0.44）确保覆盖升级生效；以后改 ui 必须递增 ui 版本。底栏图4样式（白悬浮胶囊 82% 宽、选中珊瑚橙填充块+白图标+橙字、点播/电视），一次性迁移 xiaochengNavDefaultsV2 强制经典+图文+关自定义导航+珊瑚橙（dynamicColor 关，否则壁纸色盖珊瑚橙；用户可在设置再开）。整体奶油暖白 FFF6EE/白卡/珊瑚橙 F96D4A 手调 tones/暖棕灰字，深色暖黑灰。筛选默认关（key t4ProShowFiltersV2_）。图标 2048 超采样重绘无阴影（奶油底+珊瑚橙圆角方+白三角），全密度 legacy/round/foreground/backdrop/monochrome/night。versionCode 2000003。
- 2026-12-31 图标换 F 黑底飘带款（用户选定）：以原图为唯一源程序化抠飘带，白天奶油白底 FFF6EE、黑夜深蓝黑底 0C112B，仅换底色飘带原样；mipmap + mipmap-night 两套全密度 legacy/round/foreground/backdrop/monochrome，values/values-night ic_launcher_background 对应两色。启动器是否随深色模式切 night 图标取决于启动器（ColorOS 等可能只用默认/主题图标），白天版为默认。versionCode 2000004。注：运行时重启会清 /tmp（init 脚本需重建）并杀 relay.py，需重启 relay 再构建。
- 2026-12-31 图标缩小（飘带高 61%→47%）+底栏缩小（54dp/72%宽/选中块40x26/图标19/字9，参照1.0）+tab转场优化（200/120ms无延迟，修电视→设置黑块残影）+关于页链接换 yeyuemin/xiaocheng-player(+/releases)+版权行 © 2027 by 小橙（保留AGPL上游署名）+浅色对齐1.0奶油粉白 FFF5F0/浅粉卡片；ui 插件 1.0.47。versionCode 2000005。
- 2026-12-31 界面再对齐1.0：底色浅奶油粉白 FFF8F3、卡片/选项块深一档浅粉杏 FFEDE2/FFE1D1（tint 染色底色弱/卡片强保层次）、设置组圆角24dp、行高60/68、图标浅粉底+暖棕图标、底栏收窄64%宽52dp选中胶囊38x25、图标飘带47%→41%白天/黑夜同步；ui 1.0.48，versionCode 2000006，产物 xiaocheng-player-2.0.0.apk（新命名）同步 xiaocheng-2.0.0.apk。
- 2026-12-31 图标定稿换切半橙子+绿三角+叶子（用户选定源图 e34cf182，程序化抠主体）：白天奶油白底 FFF6EE、黑夜深蓝黑 0C112B 仅换底色主体原样，主体约占画布58%（adaptive前景88%），mipmap+mipmap-night全密度legacy/round/foreground/backdrop/monochrome，values FFF6EE/values-night 0C112B。versionCode 2000007，产物 xiaocheng-player-2.0.0.apk 同步 xiaocheng-2.0.0.apk。
- 2026-12-31 图标主体缩小修复铺满：adaptive foreground/monochrome 主体 88%→40%（108dp画布），72dp可见区约60%，叶子完整、四周奶油白FFF6EE/黑夜0C112B底；legacy/round/backdrop不变，mipmap+mipmap-night全密度。versionCode 2000008。
- 2026-12-31 底栏动态参考1.0（橙胶囊38x25 spring滑动、图标放大1.08、颜色渐变）+浅色对齐1.0色值（底FFF8F0/卡FFF1E6/次FFE9DF/线F3E2D3，tint染色减弱）+删更新日志/开源贡献者（入口+页面+数据代码全删，保留AGPL署名）+删插件市场顶部Star横幅/SDK卡（OpenSourceStarMarketBanner函数及调用删，启动弹窗/更新条保留）+关于页加官方TG频道 t.me/+XkWuQVOTD2VkNDA1+图标主体放大1.15倍（可见区约69%）；ui 1.0.49，versionCode 2000009。
- 2026-12-31 关于页改（鲸落影视二改）+删分发须知/使用提醒/第三方服务+协议按钮等宽同高单行+副标题自娱自乐，如侵权则删；图标主体放大至可见区约75%；底栏选中1.0精确渐变 FD7A57@0.85→FF9A3D@0.62+白边+玻璃液态宽胶囊92%/64dp选中大胶囊；分类chips缩小(42/26/13sp)且筛选/样式/下拉移到顶栏；效果图加载动画(84dp珊瑚弧环+文案+三点)、全局奶油粉渐变背景、源头像36dp圆角方形；ui 1.0.50，versionCode 2000010。
- 2026-12-31 左上源头像改圆形(CircleShape+Crop，经典36dp/现代30dp)+右上图标紧凑缩小(经典24→20dp间距16→10、分类工具钮20x28/17dp，现代34/20→30/18)+分类选项紧凑缩小(经典栏42→36dp、chip高26→22/字13→12/内边距7x2，现代栏46→40、tab32→28/字15→13)+背景渐变调淡(FFF8F1/FFF2EC/FFFBF7)+桌面图标主体放大1.07倍(可见区约75%→约80%，叶子完整，foreground/monochrome/legacy/round全密度，白天黑夜同图仅底色不同)；ui 1.0.51，versionCode 2000011，产物 xiaocheng-player-2.0.0.apk 同步 xiaocheng-2.0.0.apk，未真机验证。
- 2026-12-31 黑夜背景按效果图做暗（深蓝渐变0A1E3A→071426→040B18+气泡，Night色板改深蓝）、白天奶油粉渐变+桃色气泡；图标四周圆润（播放器legacy/backdrop+后台图标22%圆角透明裁切，白天黑夜）；ui 1.0.52，versionCode 2000013，后台1.1.3。
- 2026-12-31 关于页副标题改「自娱自乐，侵权则删」+发布页/项目主页/官方TG行紧凑+开源协议内容默认隐藏点击展开；插件默认全装：seed 扩到14个（ui,media3,java,quickjs,python,node,ijk,zhuiju,nodeprojects,webpages,comic,novel,audio,ssh，仅排除demo示例），首启自动预装、用户删过的不重装；市场30组件里外部模块（猫源引擎/央视/dr/多聚/海阔/镜汐/MusicK等）不在源码内无法内置，仍需市场获取。体积52MB→约98MB（node运行时37MB+IJK6MB为主），仅arm64。底栏液态玻璃重选跳样式修复：根因默认内置玻璃胶囊（自定义导航未启用）但材质页显示液态玻璃已选、重选误启用自定义导航；NavChoices重选当前项改为无操作 + 一次性迁移V3把「默认配置+已启用」恢复未启用。ui 1.0.53，versionCode 2000014。
- 2026-12-31 右上按钮统一规格（经典18dp图标/22dp按钮宽/2dp间距、现代24dp按钮/18dp图标）+插件市场30组件全部默认装：seed koreplugin扩到15个（含demo，本地重签）+20个VPM模块下载内置（build/seed-vpm/*.vpm，目录sha256逐个校验，封包注入assets/koreplay/seed-vpm/，VpmRuntime首启后台prepare/commit验签预装、marker防卸载重装、冲突模块保持停用）+数据安全加自动备份开关（LocalAutoBackup，打开先备一份后每天一份到下载/XiaochengBackup保留7份，关取消调度）+删无用代码（contributors素材、ChangelogData+syncChangelog任务、META-INF版本元数据排除）。体积98MB→约177MB（VPM约76MB为主）。ui 1.0.54，versionCode 2000015。重打包seed参数加demo，VPM文件在build/seed-vpm（清单seed-vpm-manifest.json）。
- 2026-12-31 瘦身追加：排除BouncyCastle Picnic/seamless swing+schemas、删XWalk死代码（XWalkUtils+xwalk aar+keep规则+PARSE_WEBVIEW）、删ContributorsDataTest、core app_icon只留hdpi、黑夜图标与白天相同的前景/单色图去重、resConfigs只留zh/en、插件载荷zip压缩级别9。ui 1.0.55，versionCode 2000016。XZ换压缩约再省19MB但改插件格式有兼容风险，未做。
- 2026-12-31 插件改回只默认5个（ui,media3,java,quickjs,python）：删seed-vpm全量预装代码（VpmRuntime.seedBundledModulesAsync+mobile-protection seedVpmDir注入+build/seed-vpm文件），一次性清理已装其余koreplugin与全部VPM模块（标记.xiaocheng-only-five-v1，数据保留，之后手动安装不受影响）；右上按钮再紧凑（经典20dp按钮/0间距视觉间隔2dp、现代20dp按钮），分类间距默认8→3dp一次性迁移（旧默认才改）+chip内边距收紧；删无用代码/压缩（ui-tooling-preview移debug、META-INF LICENSE/NOTICE/签名元数据排除、图标PNG无损优化）。体积173MB→约48MB。ui 1.0.56，versionCode 2000017。重打包seed参数只给5个。
- 2026-12-31 点播页右上按钮收起：常驻历史+筛选+展开箭头，其余（推送/搜索/收藏/样式/全部分类）收进下拉菜单（点击箭头展开、再点或点外部收起，功能不删；悬浮推送开启时菜单内不重复推送），经典（HomeTopBar+CategoryFilterAction/CategoryOverflowItems，旧CategoryActions删除）与现代（ModernHomeHeader菜单+ModernCategoryBar只留筛选）都改；ui 1.0.57，versionCode 2000018，产物 xiaocheng-player-2.0.0.apk 同步 xiaocheng-2.0.0.apk，未真机验证。
- 2026-12-31 右上玻璃圆钮定版（用户三版选一）：常驻历史/搜索/筛选/大海报样式/展开箭头，图标21dp玻璃圆形底衬32-34dp白天黑夜适配、间距2dp，下拉只剩推送/我的收藏，全部分类选项连代码删（CategorySheet等清理，分类横滑保留）；ui 1.0.58，versionCode 2000019，产物 小橙播放器2.0.0.apk（中文名+版本号+.apk新格式）同步 xiaocheng-player-2.0.0.apk/xiaocheng-2.0.0.apk，未真机验证。
- 2027-01-01 已打包 versionCode 2000020：点播页筛选隐藏进右上展开箭头下拉（经典+现代，常驻历史/搜索/大海报样式/箭头，下拉筛选/推送/我的收藏）；分类胶囊等宽已取消恢复自适应原样；样式按钮图标与当前格式对应互换（网格三列/大网格两列、列表/列表二，经典+现代）；底栏默认液态玻璃（独立自定义导航开+快速套用液态玻璃，新装默认、覆盖首次仅对未手动改过的默认导航生效、手动改过保留，迁移 xiaochengNavLiquidDefaultV5）；ui 1.0.59，打包时 versionCode 递增（>2000019）。
- 2027-01-01 已打包 versionCode 2000021：右上箭头下拉筛选始终显示（经典+现代，无筛选数据置灰、点击提示「当前分类暂无筛选」不消失，有数据正常开关）+下拉框缩小142dp、推送/收藏/筛选字图标间距紧凑、图标样式不变（筛选/纸飞机/爱心）；ui 1.0.60。
- 2027-01-01 Node 市场安装失败预改（未打包）：根因市场插件清单 applicationId=com.koreplay.mobile 且原版签名，PluginPackageInstaller 校验包名=BuildConfig.APPLICATION_ID(com.dsplayer.ds_player)、证书=小橙固定签名、native 密钥绑定，放宽校验也解不开原版加密载荷；原版能装、小橙不能。修法：node+nodeprojects 本地重签随包 seed 内置（打包参数已加，体积约+37MB），purge 保留名单加两插件，.xiaocheng-node-seed-v1 一次性放行此前被清理的 Node 重装。打包时 versionCode 递增（>2000021），ui 版本按改动递增。
- 2027-01-01 自建插件市场预改（未打包）：默认市场源改 yeyuemin/xiaocheng-player-market 的 market/catalog.json，旧 JLPlay 默认源自动迁移（其插件签名与小橙不兼容）；市场仓脚手架在 ~/workspace/xiaocheng-player-market（catalog 模板+gen_catalog.py 生成 size/sha256）。上线需：建公开仓、本地构建全部源码插件（ui/media3/java/quickjs/python/node/ijk/zhuiju/nodeprojects/webpages/comic/novel/audio/ssh/demo）用小橙固定签名封包、传 Release、生成 catalog 推送；外部 VPM 模块无源码不能重签，只能按发布者签名原样托管并确认授权。打包时 versionCode>2000021。
- 2027-01-01 预改未打包：删满888解锁PC端开源框连代码（OpenSourceStarComponents.kt/OpenSourceStarRepository.kt 整文件删，PluginUpdateNotice 两处 strip、MobileRoot 与 MainActivity 启动弹窗及 init 全删，源码已无 OpenSourceStar 引用）；ui 插件预升 1.0.61，下次打包 versionCode 须 >2000022。效果图 workspace/your_files/player-remove-888-effect.png（基于用户截图裁剪展示）。
- 2027-01-01 电视页闪退预改（未打包）：根因直播默认 EXO、卡顿自愈阶梯第二步切 IJK 内核，但 seed 7 插件不含 ijk 且用户未装，PlayerHelper.updateCfg 的 ExecutionGuard.require("ijk") 抛「尚未安装 ijk 插件」未捕获闪退（播一段时间卡顿重连后再卡才触发，与用户反馈吻合；手动选 IJK/直播配置指定 IJK 同样会崩）。修法：LivePlayerManager.init/changeLivePlayerType 未装 ijk 回退 EXO、switchLivePlayer 切 IJK 前查 available 没装返回 false 改走换线路；PlayerHelper.updateCfg 两重载未装 ijk 一律回退 EXO（连带保护点播）。临时 workaround：用户从自建市场装 IJK 插件也可避开。打包时 versionCode>2000022（与删888框 ui 1.0.61 同包）。
- 2027-01-01 已打包 versionCode 2000023：删满888框连代码 + 电视闪退修复（未装IJK回退EXO）同包，ui 1.0.61，seed 7插件，85,422,598字节，只中文名 小橙播放器2.0.0.apk，未真机验证。
- 2027-01-01 演员库页内播放预改（未打包）：截图报「当前Koreplay版本不支持页内播放，请升级到2027.01.02」；核对 ingriddaleusag-dotcom/Koreplay（原作者新仓，HEAD 仅比本地合并点多离线下载等提交）与本地：module-sdk.jar 完全一致、VPM SUPPORTED 能力集一致、versionName 同为 2.0.0，该仓并无页内播放新接口——日期式宿主版本是 fanren/合影版的门控（演员库1.1.7 注明须宿主2027.01.04）。预改：app-mobile/build.gradle 新增 -PkoreplayVersionName 开关（默认仍2.0.0；传日期版时 versionCode 占位、真实码仍 -PmobileVersionCode 注入）；VpmRuntime.SUPPORTED 增 page.playback/detail.playback.inline/player.inline。下次打包须加 -PkoreplayVersionName=2027.01.04、versionCode>2000023；文件名/对外版本号是否随之改日期式待主人定。未真机验证：若模块除版本门控外还调合影版私有接口，仍可能起播失败，需实测截图。
- 2027-01-01 已打包 versionCode 2000024 日期版本号2027.01.04（文件名小橙播放器2027.01.04.apk）：同步上游JLPlay b45（host/seed 1.0.45，ui 1.0.62），含演员库页内播放能力声明，未真机验证。
- 2027-01-01 演员库页内播放仍不行（2000024 实测）后参考演员库地址合影版预改（未打包）：根因纠正——不是版本号门控。合影版 2027.01.01/01.02 发布说明与演员库 1.1.7 插件 dex 核对：模块反射实例化宿主类 com.github.tvbox.osc.mobile.plugins.vpm.VpmInlinePlayerView 并强转 com.fongmi.vodplus.module.player.InlinePlayer（8 方法：setLines(String,int,String)/playLine/togglePlay/stopPlayback/releasePlayer/isFullscreen/exitFullscreenIfNeeded/setEventListener(Consumer)），小橙此前根本没有这两个类，改 versionName=2027.01.04 无效。预改：新增 InlinePlayer.java（com.fongmi.vodplus.module.player）+ VpmInlinePlayerView.java（plugins.vpm，FrameLayout+media3 Exo/PlayerView，线路 headers 全请求注入、Referer 域名兜底、HLS 显式 mime、失败/25s 未就绪自动换线回 {"type":"line","index":N}、全失败回 {"type":"error",...}、全屏挪 decorView 横屏、detach 延时暂停）；proguard 显式 keep 两类（宿主无静态引用防 R8 裁掉，合影版 01.02 即栽在此）；ModuleClassLoader 已共享两包前缀、封包 classCapability 两类均归 host、media3/ui 插件 dex 注入宿主类加载器可达。javac 对 release 类产物编译通过且签名与插件 dex 逐一对齐。打包时 versionCode>2000024；versionName 不必再用日期式（是否恢复 2.0.0/b45 命名待主人定）。未真机验证：起播出画出声、换线、全屏返回待实测。
- 2027-01-01 已打包 versionCode 2000025 versionName 2.0.0（上游 JLPlay v2.0.0-b45，host/seed 1.0.45，ui 1.0.62）：含演员库页内播放 VpmInlinePlayerView/InlinePlayer，seed 7插件，85,438,982字节，只中文名 小橙播放器2.0.0.apk，未真机验证。
- 2027-01-02 已打包 versionCode 2000026 versionName 2.0.0（上游 JLPlay v2.0.0-b46，commit a70c8f19，host/seed 1.0.46，ui 1.0.63）：b46 新增离线下载插件（市场扩展 download 1.0.46，非 seed）+新年启动动画（保留，免责声明/开源来信仍删）+剧集地址画质解析统一；小橙改动全保留，seed 7插件，85,742,152字节，只中文名 小橙播放器2.0.0.apk，未真机验证。
- 2027-01-02 已打包 versionCode 2000027 versionName 2.0.0（上游 JLPlay v2.0.0-b46，host/seed 1.0.46，ui 1.0.64）：新增本体在线更新（查 yeyuemin/xiaocheng-player 最新 Release，打开自动检测+关于页点「版本 2.0.0」胶囊手动检测，款式A奶油卡片弹窗确认才下载，校验包名/版本/签名后提示安装）；seed 7插件，85,750,344字节，只中文名 小橙播放器2.0.0.apk，未真机验证。Release tag v2.0.0-b46，说明须含 versionCode: 2000027。
- 2027-01-03 已打包 versionCode 2000028 versionName 2.0.0（上游 v2.0.0-b46 基线）：演员库页内播放全屏修复（media3 全屏回调 shouldBeFullscreen 语义纠正 + VpmPageActivity configChanges 与 MainActivity 对齐，横屏不重建）+ 更新界面第三款极简高级（纯白大字、右侧大号 build 号、当前/最新版本左右对齐、取消浅灰、立即下载/立即安装橙底，流程同计算器三步同框：弹框新旧版本→同框下载进度百分比/大小→完成按钮变立即安装，失败同框重下）；seed 7插件，85,754,440字节，英文名 XiaochengPlayer2.0.0.apk，固定签名，未真机验证。
