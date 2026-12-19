# 参与 GalAether

## 先选合适的入口

- 运行不了某款作品、黑屏或无声，请填写[游戏兼容性反馈](https://github.com/NZNMC/GalAether/issues/new?template=compatibility.yml)。
- 应用闪退、下载中断、布局异常或功能建议，请使用[问题与建议表单](https://github.com/NZNMC/GalAether/issues/new/choose)。
- 隐私与安全问题请[私下报告](SECURITY.md)。有关作品权利请参阅[权利人指引](docs/legal/DMCA.md)。

提交前可以搜索已有讨论。如果已经有人反馈，补充你的设备、版本和复现步骤就很有帮助。

## 本地开发

按 [README 构建说明](README.md#本地构建) 准备 Android SDK、NDK 和 JDK。首次构建需要联网下载依赖。在本地配置 SDK 路径，不要提交 `local.properties`、签名文件或账号信息。

```bash
./gradlew :app:assembleDebug
./gradlew :app:testDebugUnitTest :winlator:testDebugUnitTest
```

修改界面时请检查浅色、深色、小屏和横屏。修改下载逻辑时请说明测试过哪些断网与恢复场景。修改运行引擎时，请区分模拟器测试、真机测试和未验证的情况。

## 提交改动

从 `main` 创建分支，一次提交聚焦一个问题。在 Pull Request 里说明改动原因、验证方法和仍有疑问的地方。界面变化可以附上脱敏截图。请勿提交游戏本体、私人存档、授权信息、本地构建产物或没有再分发许可的资源。

保留第三方代码的版权声明，引用外部实现时请说明来源、版本和许可。引擎变动请同步更新相关修改记录。参与前请阅读[社区约定](CODE_OF_CONDUCT.md)。
