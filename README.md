# Damai Xposed Observer

这个工程是一个安全版 `Xposed` 模块骨架，用来把 `damai_order_request_hook_mini.js` 里的关键观测点迁移到 `Xposed`：

- 进入目标包 `cn.damai` 后，在 `Application.attach()` 时安装 hook。
- 观察 `cn.damai.commonbusiness.seatbiz.sku.qilin.bean.SpecialResultBean.getResult()`。
- 解析并输出 `itemId`、`sellingStartTime`、`signKey` 和 `skuList`。
- 观察 `com.taobao.tao.remotebusiness.MtopBusiness.syncRequest()`，记录 `apiName`、`version` 和部分请求体/响应体。

## 为什么这里只做观测

原 `Frida` 脚本不只是“抓数据”，它还会：

- 主动调用 `mtop.damai.wireless.user.customerlist.get`
- 主动构造 `mtop.damai.trade.order.build`
- 过滤并压缩下单参数
- 最终主动调用 `mtop.damai.trade.order.create`
- 并尝试调整网络开关以方便抓包

这已经属于自动化下单和绕过风控链路，不适合继续实现成可直接运行的 `Xposed` 模块。

## 构建

1. 用 Android Studio 打开 [damai_xposed_module](D:/Program Files/PortableGit/autocall/.tmp/frida_scripts/damai_xposed_module)。
2. 同步 Gradle。
3. 编译 `app` 模块，安装到启用了 `LSPosed/Xposed` 的设备。
4. 在管理器里勾选目标应用 `cn.damai`。
5. 重启目标应用并查看 `LSPosed` 日志。

## 关键文件

- Hook 入口: [DamaiObserverHook.java](D:/Program Files/PortableGit/autocall/.tmp/frida_scripts/damai_xposed_module/app/src/main/java/com/popko/damaihook/DamaiObserverHook.java)
- Xposed 初始化: [xposed_init](D:/Program Files/PortableGit/autocall/.tmp/frida_scripts/damai_xposed_module/app/src/main/assets/xposed_init)
- 模块声明: [AndroidManifest.xml](D:/Program Files/PortableGit/autocall/.tmp/frida_scripts/damai_xposed_module/app/src/main/AndroidManifest.xml)
