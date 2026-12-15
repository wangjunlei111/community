# 1. 从空目录到第一张网页

[学习目录](README.md) · 从这里开始

先让一个请求走通，再接数据库和 GitHub。第一次学习时，最有价值的结果是能指出「浏览器里的这行字，究竟由哪一行 Java 决定」。

## 1. 先跑通仓库里的成品

在包含 `pom.xml` 和 `mvnw.cmd` 的目录打开 PowerShell。项目在 POM 中声明 Java 21。

新建学习环境可以直接选择 JDK 21。IDEA 的项目 SDK、Maven 运行器和终端可能各用一个 JDK，遇到编译错误先对照下面两条命令。

~~~powershell
java -version
.\mvnw.cmd -v
.\mvnw.cmd test
.\mvnw.cmd spring-boot:run
~~~

第一次运行 Maven Wrapper 需要获取 Maven 和依赖。看到 `Started CommunityApplication` 后打开 [本地首页](http://localhost:8887/)。

访客可以先看首页，不需要为了验证项目启动就填入 GitHub 密钥。第一次使用空库时，空帖子列表是正常结果。

**已有数据时先看这里。** 默认连接是 `jdbc:h2:file:./data/community`，相对路径跟随进程工作目录。启动会执行待处理的 Flyway 迁移。只想练习，可以在新的 PowerShell 窗口使用另一份数据库和端口。

~~~powershell
$env:SPRING_DATASOURCE_URL = 'jdbc:h2:mem:community_lesson'
$env:SERVER_PORT = '8890'
.\mvnw.cmd spring-boot:run
~~~

此时打开 `http://localhost:8890/`。停止进程后内存数据会丢失。关闭这个终端即可隔离环境变量。练习真实登录请回到 8887，或同步修改应用和 GitHub 端的回调地址。

## 2. 自己从零写一个最小版本

另建练习目录，别在完整项目里再写一个映射到 `/` 的 Controller。以本仓库 [pom.xml](../pom.xml) 为对照，先复制 Maven Wrapper、`.mvn` 和 POM 的父项目、坐标、Java 版本、构建插件。

第一步只需要 Web MVC 和 Thymeleaf。等数据库配置准备好再加入 JDBC 等依赖，避免启动时先被数据源错误打断。

~~~text
src/main/
  java/com/_596/community/
    CommunityApplication.java
    controller/IndexController.java
  resources/
    application.properties
    templates/index.html
    static/css/
~~~

启动类放在业务包的上层。`@SpringBootApplication` 让 Spring 从该包向下扫描组件，`SpringApplication.run` 创建应用上下文并启动内嵌服务器。

下例是练习版本，成品还用 `@EnableScheduling` 开启阅读记录清理。

~~~java
package com._596.community;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class CommunityApplication {
    public static void main(String[] args) {
        SpringApplication.run(CommunityApplication.class, args);
    }
}
~~~

在 `application.properties` 写入 `server.port=8887`。另建控制器。

~~~java
package com._596.community.controller;

import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class IndexController {
    @GetMapping("/")
    public String index(Model model) {
        model.addAttribute("title", "最新讨论");
        return "index";
    }
}
~~~

在 `templates/index.html` 放入以下内容。

~~~html
<!doctype html>
<html lang="zh-CN" xmlns:th="http://www.thymeleaf.org">
<head><meta charset="utf-8"><title>596 游戏社区</title></head>
<body><h1 th:text="${title}">预览标题</h1></body>
</html>
~~~

浏览器访问 `/` 时，Spring MVC 根据路径和 HTTP 方法选择控制器。`Model` 只携带这次渲染要用的数据。

返回字符串 `index` 后，视图解析器找到模板，Thymeleaf 把标题写入 HTML，浏览器收到处理后的页面。`xmlns:th` 声明模板属性的命名空间，便于编辑器识别。直接双击 HTML 文件只会看到静态预览。

**动手验证** 把 Java 中的标题改为「联机大厅」，保留模板的「预览标题」。重新编译后在浏览器查看网页源代码，确认实际收到哪一个标题。再加上 `@ResponseBody`，观察为什么页面变成了纯文本 `index`，然后撤销练习。

## 3. 接下来按什么顺序增加依赖

| 要解决的问题 | 本仓库的选择 | 完成标志 |
| --- | --- | --- |
| 路由和模板 | spring-boot-starter-webmvc、thymeleaf | 首页接收到 Model |
| 连接和建表 | JDBC、HikariCP、H2、Flyway | 空库启动能看到迁移记录 |
| 执行 SQL | mybatis-spring-boot-starter | 接口方法能返回 Java 对象 |
| 减少样板代码 | Lombok、编译器注解处理器 | final 依赖能通过构造器注入 |
| 请求 GitHub | OkHttp、Fastjson | 能把响应转成 GithubUser |
| 跨重启保留会话 | Spring Session JDBC | 浏览器 Cookie 能找到数据库会话 |
| 交互和样式 | 项目自带 jQuery、Bootstrap、业务 JS/CSS | 脚本和样式请求为 200 |
| 开发和验证 | DevTools、测试 starter | 编译后能开发重启，测试可独立运行 |

## 4. 找代码的地图

- `src/main/java` 里的 `controller` 接收请求，`service` 组织业务，`mapper` 写查询，`provider` 连接 GitHub。`dto` 放页面或接口的数据，`generated` 由生成器维护。
- `interceptor` 决定请求能否进入受保护的方法，`exception` 决定异常应当怎样呈现。
- `resources/templates` 由服务器渲染。`resources/static/js/comment.js` 在浏览器运行，引用路径是 `/js/comment.js`。
- `resources/db/migration` 是数据库演变记录。`src/main/mybatis` 是生成器配置。`src/test/java` 放自动测试。`target` 是构建输出，修改里面的副本会在下次构建时丢失。

IDEA 中把断点放在 IndexController 的第一条语句。用 Debug 启动后访问首页，查看 page 和 tag，再单步进入 QuestionService。

开发时 Build → Build Project 会把改动编译到输出目录，DevTools 监听类路径变化。数据库迁移或类名大小写变化后，建议停止、重新构建再启动。

## 源码索引

- [CommunityApplication.java](../src/main/java/com/_596/community/CommunityApplication.java)
- [IndexController.java](../src/main/java/com/_596/community/controller/IndexController.java)
- [application.properties](../src/main/resources/application.properties)
- [index.html](../src/main/resources/templates/index.html)

---

[返回目录](README.md) · 下一章 [设计表、写迁移，再让 MyBatis 读写数据](02-storage.md)
