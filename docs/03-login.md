# 3. GitHub 登录、会话和访问权限

[学习目录](README.md) · 上一章 [设计表、写迁移，再让 MyBatis 读写数据](02-storage.md)

本章要解决三个独立问题。GitHub 如何证明身份，本站怎样记住身份，某个操作是否允许这个人执行。用不同的数据解决这三个问题，后面排查登录错误会简单很多。

## 1. 先准备开发配置

在 GitHub 的 OAuth App 中设置本地首页 `http://localhost:8887/` 和回调 `http://localhost:8887/callback`。

项目通过 `spring.config.import=optional:file:./github-local.properties` 加载工作目录的本地文件。这个文件已列入 .gitignore。可按下面的格式填写自己的应用配置，占位符要换成本地实际值。

~~~properties
github.client.id=YOUR_CLIENT_ID
github.client.secret=YOUR_CLIENT_SECRET
github.redirect.uri=http://localhost:8887/callback
~~~

也可以按仓库默认配置设置环境变量 `GITHUB_CLIENT_SECRET`。不要把真实密钥写进控制器、截图、测试或文档。曾经公开过的密钥要在 GitHub 端撤销并重新生成，单纯删除文字不能阻止旧密钥被使用。

`@Value("${github.client.id}")` 注入配置值。GithubProvider 和 UserMapper 通过 final 字段及 Lombok 构造器注入。前者是配置数据，后者是可以调用方法的协作对象。

## 2. 跟着一个浏览器窗口走完授权

~~~mermaid
sequenceDiagram
    participant B as 浏览器
    participant C as AuthorizeController
    participant G as GitHub
    participant D as H2
    B->>C: GET /login/github
    C->>C: 随机 state 写入 Session
    C-->>B: 302 到 GitHub
    B->>G: 登录并同意授权
    G-->>B: 302 到 /callback?code=…&state=…
    B->>C: 带会话 Cookie 访问回调
    C->>C: 校验并消费 state
    C->>G: 用 code 换 access_token
    C->>G: 携带 Bearer 凭据读取 /user
    C->>D: MERGE 用户资料
    C->>C: 更换会话 ID，写入 user
    C-->>B: 重定向到首页
~~~

1. `login` 生成随机 UUID，在 Session 中保存 `githubOAuthState`，使用 UriComponentsBuilder 构造授权 URL。当前代码请求的 scope 为 `user`。部署前可根据实际读取字段复核授权范围。
2. `callback` 用 `getSession(false)` 找原会话。`consumeOAuthState` 在匹配时删除旧值，防止同一回调反复使用。代码只保存一个待验证 state，在两个标签页相继发起登录，较早那次可能失效。
3. `getAccessToken` 用 FormBody 把客户端信息、授权码和回调地址从后端发给 GitHub。交换授权码的客户端关闭连接失败自动重试。不要通过刷新带旧 code 的回调地址测试登录。
4. `getUser` 带 Bearer 令牌读取用户。`executeJson` 是 GithubProvider 自己写的泛型辅助方法。它检查 HTTP 状态、解析响应并通过 try-with-resources 关闭 Response。解析令牌用 JSONObject，读取用户用 GithubUser.class。
5. `saveUserOnLogin` 将 GitHub ID 转成字符串保存。UserMapper.saveOnLogin 根据 ACCOUNT_ID 匹配，已有用户更新头像和修改时间，尚未设置本地资料时同步姓名和简介，保留原本的主键和创建时间。首次插入才生成新用户行。
6. 资料写入成功才调用 `changeSessionId()` 并执行 `session.setAttribute("user", user)`。后续模板通过 `session.user` 访问它。登录失败使用 Flash 属性把提示带到重定向后的首页。

## 3. 为什么头像有值，姓名和简介可能为空

~~~json
{"id":596,"login":"panda596","name":null,"bio":null,"avatar_url":"https://example.org/avatar.png"}
~~~

这是模拟响应。`GithubUser.getDisplayName()` 优先取非空白 name，否则回退 login。

`@JSONField(name = "avatar_url")` 将下划线字段映射到 avatarUrl。bio 可以合法为空，个人资料页再展示提示。不要为了显示好看把虚构的简介永久写入数据库。

**断点练习** 在 `getUser` 返回前查看 id、login、name、bio，再在 `saveUserOnLogin` 查看 User.accountId 和 User.name。最后在导航栏找到 `th:text="${session.user.displayName}"`。三处观察解释了为什么 name 为空，页面仍能显示用户名。登录成功后不再把完整 GitHub 资料写入日志。

## 4. 哪些值需要保存多久

| 名称 | 存在哪里 | 用途 |
| --- | --- | --- |
| state | 会话和授权回调 | 确认这次回调属于本次登录 |
| code | 授权回调 | 兑换访问凭据 |
| access_token | 回调处理过程 | 由服务器向 GitHub 获取资料 |
| SESSION Cookie | 浏览器 | 让 Spring Session 找到服务器会话 |
| session.user | 服务器会话 | 保存本站当前登录人 |
| user.TOKEN | 本地用户表 | 当前请求拦截器没有用它恢复登录 |
| publishToken、postCommentToken | 会话及各自表单 | 校验写请求是否带回正确会话令牌 |
| submissionId | 表单和业务表 | 判断同一次写入是否已经执行 |

当前会话超时和 Cookie 最大存活时间都配置为 7 天，一个表示服务端会话的空闲期限，另一个约束浏览器持有 Cookie 的时间。两者都会影响登录。

重启后能否继续登录还取决于 JDBC 会话数据是否保留、Cookie 是否仍有效、会话对象是否能反序列化。GithubUser 实现了 Serializable。

## 5. 拦截器如何知道哪些页面需要登录

WebConfig 注册 SessionInterceptor。请求匹配到处理器后，`preHandle` 先检查它是不是 HandlerMethod，再看方法或类有没有 `@RequireLogin`。新增的 `@CommunityAction` 还要求 POST 和有效的 actionToken。已有登录会话会重新核实封禁状态，详见[账号与权限](13-moderation.md)。

静态资源处理器和未标注的公开页面会放行。个人中心在类上标注，发布和编辑在具体方法上标注，配图读取仍然公开。

| 请求 | 未登录时的行为 |
| --- | --- |
| `GET /`、有效帖子详情和配图 | 公开读取 |
| `GET /profile/questions`、`GET /publish` | 重定向登录 |
| 带 XMLHttpRequest 标记的评论提交 | HTTP 401，页面保留草稿 |
| 带 @ResponseBody 的受保护接口 | HTTP 401，按 Accept 返回合适格式 |

登录通过后仍要检查资源权限。例如 A 和 B 都已登录，B 不能修改 A 的帖子。页面隐藏编辑按钮改善操作体验，服务端作者校验和更新条件负责权限边界。

## 6. 在帖子页登录，怎样保留草稿

> **验证方式**　访客点击某条评论的「回复」，在独立窗口完成授权。原页面应显示登录人的名称和「回复 @玩家」，无需重新打开帖子。

1. [comment.js](../src/main/resources/static/js/comment.js) 在用户点击时打开 `/login/github?popup=true`。访客想回复某人时，先在当前页记住目标 ID 和名称。如果弹窗被拦截，可点击备用链接。
2. AuthorizeController 给随机 state 加上弹窗标记，回调仍然需要与原会话完整匹配并消费一次。普通登录继续返回首页，弹窗登录成功才跳到 [login-complete.html](../src/main/resources/templates/login-complete.html)。
3. 完成页通过 BroadcastChannel 发出 signed-in，旧浏览器使用同源 storage 通知。这里不传访问令牌、Session ID 或用户资料。完成页尝试关闭，浏览器不允许时可以手动关闭。
4. 原页收到消息后以当前 Cookie 重新请求帖子，带 `refreshSession=true`，不增加阅读量。根据服务端 HTML 更新导航、作者编辑权限、评论表单令牌和列表。新会话身份以服务端为准。
5. 恢复草稿、直接回复对象与上一份提交编号，等待用户确认并点击发送。不会自动重发先前失败的请求，切换账号后也应先核对导航栏身份。

未发送的评论只保存在当前页面，主动取消回复会清空。不要在授权过程中手动刷新原帖。若会话过期后看到表单令牌失效提示，可使用「更新登录状态」。

## 7. 常见现象怎么定位

- 没有返回原来的会话。检查登录与回调是否混用了 localhost 和 127.0.0.1，查看浏览器 Network 中回调是否带回同一站点的 Cookie。
- `bad_verification_code`。从首页重新登录，检查是否重复兑换同一个 code，确认回调地址和应用配置匹配。
- `SocketTimeoutException`。在 Provider 的两个调用处分别打断点，区分换令牌超时与读取用户超时。不要把授权码或令牌粘贴到公共日志。
- 想测试访客。可以直接从右上角退出登录，也可以用无痕窗口，或在浏览器开发者工具的站点存储中移除本站 SESSION 后刷新。此操作只让该浏览器失去关联，服务器端会话可继续存在直到失效。

## 源码索引

- [AuthorizeController.java](../src/main/java/com/_596/community/controller/AuthorizeController.java)
- [GithubProvider.java](../src/main/java/com/_596/community/provider/GithubProvider.java)
- [AccessTokenDTO.java](../src/main/java/com/_596/community/dto/AccessTokenDTO.java)
- [GithubUser.java](../src/main/java/com/_596/community/dto/GithubUser.java)
- [RequireLogin.java](../src/main/java/com/_596/community/interceptor/RequireLogin.java)
- [SessionInterceptor.java](../src/main/java/com/_596/community/interceptor/SessionInterceptor.java)
- [WebConfig.java](../src/main/java/com/_596/community/interceptor/WebConfig.java)
- [navigation.html](../src/main/resources/templates/navigation.html)

---

[返回目录](README.md) · 下一章 [从发帖表单到作者编辑和图片读取](04-publish.md)
