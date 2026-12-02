# MusicOne 咪咕补充音源（实验版）

独立 `.mscp` 补充音源包，不修改 MusicOne 主程序源码或主程序构建配置。

## 当前实现

- 歌曲搜索：咪咕移动端检索接口（歌曲类型）。
- 播放解析：根据搜索结果中的 `copyrightId` 查询咪咕歌曲详情，尝试读取咪咕返回的 HTTPS 标准音质地址。
- 播放交给 MusicOne 宿主播放器；本包不实现独立播放器。
- 不声明歌词、收藏、歌单、账号登录、专辑/歌手搜索等尚未实现的能力。
- 仅用于在线点播；不提供下载或批量抓取。

## 构建

需要 JDK 17、Android SDK 37、Gradle，以及与宿主版本匹配的 `source-sdk-release.aar`。

先在 MusicOne 仓库根目录构建 SDK：

```bash
./gradlew :source-sdk:assembleRelease
```

再构建独立音源：

```bash
gradle -p source-packs/supplemental-migu \\
  -PsourceSdk=../../source-sdk/build/outputs/aar/source-sdk-release.aar \\
  packageMscp
```

产物预期位于：

```text
source-packs/supplemental-migu/build/outputs/migu-supplemental.mscp
```

调试签名只适合验证。正式分发前必须使用固定签名，并验证宿主对签名、包清单、资源包 ID 和 API 版本的要求。

## 当前限制与验证状态

这是第一阶段代码骨架，尚未通过云端 Gradle 编译，也尚未在 MusicOne 宿主中安装验证。咪咕接口可能变更、限制请求或对部分歌曲不返回可用地址；接口返回地址不等于所有歌曲都可播放。

下一阶段必须完成：编译检查 → 包清单/签名检查 → 宿主安装识别 → 搜索结果核对 → 实际播放与切歌测试。测试失败时修复本包，不修改当前可正常播放的主程序版本。

> CI 构建由仓库内的 `migu-supplemental.yml` 工作流执行；构建产物仅用于后续兼容性测试。
