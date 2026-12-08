# PackWisp

这是一个兼容 [packwiz](https://packwiz.infra.link/) 格式的 Minecraft 整合包更新器

服务于服务器整合包解决自动更新的烦恼问题，自动更新模组/内容/配置



相较于 packwiz-installer，这个项目能自动更新时删除旧模组，且保留玩家自行安装的模组

# 特色功能

| 功能           | 介绍         |
| :---           | :---         |
| 跨平台支持     | 支持 Linux / MacOS / Windows                             |
| 支持所有版本   | 支持 JRE/JDK 8 - 27 和所有游戏版本，无须模组加载器       |
| 图形GUI        | 有更新或需要选择可选模组时弹窗，显示进度、速度与线程数，可用 `--no-gui` 关闭 |
| 多线程并行下载 | 启动多个线程加速下载整合包，`-j` 可调线程数              |
| 断点续传       | 下载中断后从断点继续，不用从头重来                       |
| 备份与回滚     | 更新前自动备份旧文件，`--rollback` 一键还原              |
| 可选模组       | 支持额外可选内容，比如让玩家选择装不装光影包             |

# 如何使用

> [!CAUTION]
> 虽然 packwiz 支持客户端和服务端侧，但我强烈建议将客户端和服务端分开！！！
>
> 因为服务端更新文件会暴露在公网，这就意味这谁都可以下载非常被别人扫描下载泄露文件！除非你心大不在意
>
> 让客户端用的 packwiz 部署暴露在公网，服务端的 packwiz 在内网使用或自己手动更新
> 
> 如果你想用来给服务端，需要多服同步不同云服务器不得不暴露在公网的情况下可以尝试配置密钥或 Nginx 配置白名单

## 1. 制作 Packwiz 整合包

前置条件：拥有公网IP

可以在 [Packwiz](https://github.com/packwiz/packwiz) 的 [Github Action](https://github.com/packwiz/packwiz/actions) 中下载 Packwiz

注意！Packwiz 是一个 Cli 命令行工具，是用来做整合包的

<p align="center">
  <img src="docs/images/packwiz-layout.png" width="800">
  <br>
  <sub>做完差不多就这样，详细教程命令工具可以看官方的 [Wiki](https://packwiz.infra.link/) 或问 Ai，这里就不多说了</sub>
</p>

## 2.部署到服务器公网

制作完整合包后将你的整合包部署在公网，我这用 Docker 部署 Nginx 示例

用 Docker/Podman 好处是与宿主机隔离，不怕有人搞事情

```docker-compose.yml
services:
  packwiz-serve:
    image: nginx:alpine
    container_name: packwiz-http
    ports:
      - "8080:80" # 将容器的80端口映射到宿主机的8080
    volumes:
      - ./modpack:/usr/share/nginx/html:ro
```

部署完启动容器后，将你的整合包丢进 ./modpack/ 里

可以检查下能不能获取 pack.toml，能下载就行了

```
curl -I http://<服务器地址>:8080/pack.toml
# 也可以在浏览器下载看看
```

## 3. 配置整合包自动更新

### 方式一: 游戏启动前执行命令

此方法适合自带/捆绑启动器的整合包，需要所使用的启动器支持在游戏启动前执行命令

不太适合所有启动器，到 Prism/MulitMC 可能又是另一种命令没有统一，要玩家手动配置对小白玩家可能不太友好

然后将本 Jar 构建丢到客户端/服务端根目录或其他位置

以 HMCL 为例，写在“游戏启动前执行命令”里

<p align="center">
  <img src="docs/images/hmcl-pre-launch-command.png" width="800">
  <br>
  <sub>java -jar packwisp.jar http://<服务器ip>:8080/pack.toml</sub>
</p>

> 不同启动器或操作系统需要的命令可能不一样
>
> 比如PCL2需要改成这样: `"{java}java.exe" -jar "{verpath}packwisp.jar" http://<服务器ip>:8080/pack.toml`

现在启动客户端，应该就会检查模组并更新了。如果没有可更新的则正常无感启动游戏

至此恭喜你成功弄完所有东西，后续更新模组只要做好 Packwiz 整合包丢到服务器上就行了

### 其他方式还在想着没啥思路

# 配置文件

启动时默认读取工作目录中的 `packwisp.toml`。首次正常启动会在该目录生成一份带注释的示例。有命令行或已保存的整合包来源时继续更新，否则提示填写 `pack` 后退出

`--help`、`--version`、`--dry-run`、`--rollback` 和显式 `--config` 会跳过示例生成

```toml
pack = "https://example.com/modpack/pack.toml"
game-dir = "./minecraft"
threads = 8
no-gui = true
```

```sh
java -jar packwisp.jar --config ./launcher/packwisp.toml
java -jar packwisp.jar --config https://example.com/launcher/packwisp.toml
```

# 选项

> 这些选项都是可选的不是必须的

| 选项             | 参数             | 用途                        |
| :---             | :---             | :---                        |
| `--config`       | 路径或 URL       | 读取本地或 HTTP/HTTPS 配置                                          |
| `--no-gui`       |                  | 使用命令行界面                                                    |
| `--version`、`-V` |                 | 查看版本号                                                        |
| `--verbose`、`-v` |                 | 输出详细日志                                                      |
| `-j`             | 1 - 32 范围内    | 使用的线程数，默认16。建议根据服务器宽带及游玩人数实际情况使用    |
| `-g`             | /path/mc游戏目录 | 如果 pickwisp 在游戏根目录外，可以用 -g 指定游戏目录              |
| `--dry-run`      |                  | 只显示更新计划, 不实际修改文件                                    |
| `--rollback`     |                  | 还原到最近一次更新前                                              |
| `--keep-backups` | 1–50             | 保留的备份数量，默认 2                                              |
| `--no-backup`   |                  | 更新完成后丢弃本次备份                                              |

# 常见问题

| 问题        | 解决        |
| :---        | :---        |
| HTTP 403    | 检查日志对应服务器文件有没有读写权限                                              |
| HTTP 404    | 服务器上没有这个文件，用 `packwiz refresh` 刷新下                                 |
| HTTP 502    | 服务器炸了                                                                        |
| Read timed out | 开了VPN/双方有一方网不好或触发了服务器侧代理限速连接数之类的安全规则惩罚       |
| 下载中断/失败 | 直接重新运行即可，会自动从断点续传                                        |
| 更新后游戏起不来 | `java -jar packwisp.jar --rollback -g <游戏目录>` 还原到更新前，备份默认保留最近 2 份 |

# 小技巧和建议

## 本地同步

packwisp 不止支持 http/https。如果你的服务端整合包都在服务器本地，也可以改成 `file://<packwiz整合包路径>` 来使用

如果使用 Docker/Podman 容器开服，挂载下就好了

这样就不用弄代理了，当然也推荐使用 Git 作用相同

示例: `java -jar packwisp.jar file://mnt/mcserver/packwiz`

> Windows: `java -jar packwisp.jar file://D:/srv/mcserver/packwiz`
>
> (好像是这样，我没Windows设备没法测试)

# 从源码构建

需要 JDK。在 Linux 或 macOS 运行 `./scripts/build.sh`，在 Windows 运行 `scripts\build.bat`。构建产物位于 `dist/packwisp.jar`。

Java 源码位于 `src/main/java/icu/tatyrealms/tatykefei/packwisp/`，程序从 `Main.java` 启动。

| 目录 | 职责 |
| :--- | :--- |
| `cli/`、`ui/` | 命令行参数、控制台和图形界面 |
| `pack/` | 整合包元数据、来源和 TOML 解析 |
| `download/` | 本地和 HTTP 读取、下载与续传 |
| `state/` | 已安装文件记录与状态文件读写 |
| `update/` | 更新流程、备份、回滚与进度显示 |
| `util/` | 路径处理、哈希校验和日志等通用工具 |

# 许可证

MIT，见 [LICENSE](LICENSE)
