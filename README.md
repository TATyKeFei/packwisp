# PackWisp

这是一个兼容 [packwiz](https://packwiz.infra.link/) 格式的 Minecraft 整合包更新器

服务于服务器整合包解决自动更新的烦恼问题，自动更新模组/内容/配置

相较于 packwiz-installer，这个项目能自动更新时删除旧模组，且保留玩家自行安装的模组

# 特色功能

| 功能           | 介绍         |
| :---           | :---         |
| 跨平台支持     | 支持 Linux / MacOS / Windows                             |
| 支持所有版本   | 支持 JRE/JDK 8 - 27 和所有游戏版本，无须模组加载器       |
| 图形GUI        | 当有更新显示更新进度条及可选模组 `可加-nogui关闭gui`     |
| 多线程并行下载 | 启动多个线程加速下载整合包                               |
| 可选模组       | 支持额外可选内容，比如让玩家选择装不装光影包             |

# 如何使用

> [!CAUTION]
> 强烈建议将客户端和服务端分开！！！让客户端的 packwiz 部署暴露在公网，服务端的 packwiz 在内网使用或自己手动更新
> 
> 如果你想用来给服务端，需要多服同步不同云服务器不得不暴露在公网的情况下可以尝试配置密钥或 Nginx 配置白名单

## 1. 制作 Packwiz 整合包

前置条件：拥有公网IP

可以在 [Packwiz](https://github.com/packwiz/packwiz) 的 [Github Action](https://github.com/packwiz/packwiz/actions) 中下载 Packwiz

注意！Packwiz 是一个 Cli 命令行工具，是用来做整合包的

<p align="center">
  <img src=".docs/docs1.png" width="800">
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

想要玩家在启动时自动检查并更新，需要所使用的启动器支持在游戏启动前执行命令

然后将本 Jar 构建丢到客户端/服务端根目录或其他位置

以 HMCL 为例，写在“游戏启动前执行命令”里

<p align="center">
  <img src=".docs/docs2.png" width="800">
  <br>
  <sub>java -jar packwisp.jar http://<服务器ip>:8080/pack.toml</sub>
</p>

> 不同启动器或操作系统需要的命令可能不一样
>
> 比如PCL2需要改成这样: `"{java}java.exe" -jar "{verpath}packwisp.jar" http://<服务器ip>:8080/pack.toml`

现在启动客户端，应该就会检查模组并更新了。如果没有可更新的则正常无感启动游戏

至此恭喜你成功弄完所有东西，后续更新模组只要做好 Packwiz 整合包丢到服务器上就行了

# 选项

> 这些选项都是可选的不是必须的

| 选项             | 参数             | 用途                        |
| :---             | :---             | :---                        |
| `-nogui`         |                  | 无 Gui 下后台运行           |
| `-j`             | 1 - 32 范围内    | 使用的线程数，建议根据服务器实际情况使用 |
| `-g`             | /path/mc游戏目录 | 如果 pickwisp 在游戏根目录外，可以用 -g 指定游戏目录 |

# 常见问题

| 问题        | 解决        |
| :---        | :---        |
| HTTP 403    | 检查日志对应服务器文件有没有读写权限    |
| HTTP 404    | 服务器上没有这个文件                    |

# 许可证

MIT，见 [LICENSE](LICENSE)
