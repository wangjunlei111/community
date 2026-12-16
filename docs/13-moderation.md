# 13. 账号、权限与举报处理

[开发手册](README.md) · [上一篇　发布与组队](12-publishing-teams.md) · [登录基础](03-login.md)

## 1. 先配置管理员

默认管理员列表为空。新建账号和第一个登录的账号都不会自动成为管理员。权限依据是 GitHub 的数字账号 ID，对应本地表的 ACCOUNT_ID。昵称可以修改，不能用来判断权限。

~~~sql
SELECT ID, ACCOUNT_ID, NAME, BANNED FROM "user" ORDER BY ID;
~~~

确认受信任的账号后，在 IDEA 的运行配置中增加环境变量 `COMMUNITY_ADMIN_IDS`，值为一个或多个用英文逗号隔开的 GitHub 数字 ID。也可在 PowerShell 当前会话启动应用。下方只使用示例编号，实际运行前换成自己的值。

~~~powershell
$env:COMMUNITY_ADMIN_IDS = "12345678,87654321"
.\mvnw.cmd spring-boot:run
~~~

[AccessService](../src/main/java/com/_596/community/service/AccessService.java) 读取配置项 `community.admin-ids`，去空白、验证数字并去重。修改配置后重启应用。管理员登录后，在右上角菜单进入「社区管理」。普通用户直接访问 `/admin` 会得到 403。

| 身份 | 能做什么 | 服务端检查 |
| --- | --- | --- |
| 访客 | 搜索、浏览、读取公开配图 | 目标帖子可见 |
| 登录用户 | 发帖、评论、互动、保存草稿、举报他人内容 | Session、账号状态、表单令牌 |
| 作者 | 编辑自己的帖子或评论、删除自己的内容 | 查询真实作者与当前用户比较 |
| 队长 | 审核队伍申请、结束招募 | 锁定帖子后检查 CREATOR |
| 管理员 | 处理举报、下架帖子、置顶、加精、封禁或解封普通账号 | 每个管理入口验证 Viewer.admin |
| 被封禁用户 | 可作为访客浏览公开内容 | 拒绝登录，已有登录会话在下次访问时失效 |

管理员不能借管理权限改写别人的帖子或评论，也不能通过页面封禁名单中的管理员。

## 2. 一次 POST 怎样证明操作人身份

以取消收藏为例，前端只发送帖子编号、动作和目标状态，以及防跨站请求伪造的令牌。当前用户由服务端决定。

~~~text
POST /posts/42/actions/favorite
  → SessionInterceptor 读取 Session 中的 GithubUser
  → AccessService 通过 ACCOUNT_ID 查询本地用户及封禁状态
  → 在请求中放入 Viewer(本地用户 ID, 是否管理员)
  → 检查 @CommunityAction 的 POST 方法和 actionToken
  → Controller 读取 @RequestAttribute Viewer
  → Service 验证目标、权限与业务状态
  → Mapper 修改当前用户与帖子的关系
~~~

[SessionInterceptor](../src/main/java/com/_596/community/interceptor/SessionInterceptor.java) 只处理 MVC 方法，普通静态资源不执行账号查询。访客检查不主动创建 Session。登录用户访问动态接口时会核实本地账号，代价是一次账号查询，收益是封禁可作用于旧会话。

[CommunityAction](../src/main/java/com/_596/community/interceptor/CommunityAction.java) 用于新增的表单写入。原有发布、评论、消息中心仍各自使用 FormToken。登录成功会更换会话编号并清除旧令牌，页面重新生成表单。隐藏按钮只能改善界面，实际授权在服务端完成。

### 修改资料与退出

1. `POST /profile/details` 更新本地名称和简介。名称不能为空，最长 50 字，简介最长 500 字。
2. [UserMapper](../src/main/java/com/_596/community/mapper/UserMapper.java) 同时写入 LOCAL_PROFILE=TRUE。再次登录时保留本地名称和简介，头像继续同步 GitHub。
3. 当前 Session 同步保存新资料。另一个设备上已打开的旧会话可能仍显示更新前的昵称，重新登录后会加载数据库值。
4. `POST /logout` 校验令牌后调用 session.invalidate()，退出当前浏览器的社区会话。GitHub 本身的登录状态和其他设备上的会话独立保留。

## 3. 一条举报如何落库

普通用户在别人的帖子或评论旁展开「举报」。两者复用 [navigation.html 中的 report 片段](../src/main/resources/templates/navigation.html) 和同一个接口 `POST /posts/{id}/report`。

- 无 comment 参数时，目标是整个帖子。
- 有 comment 参数时，要求评论存在、未删除并且属于路径指定的帖子。
- 原因去掉首尾空白后必须为 1 至 500 字。不能举报自己的帖子或评论。
- [ModerationService.report](../src/main/java/com/_596/community/service/ModerationService.java) 先锁定有效帖子，同一个人对同一目标重复提交未处理举报，只保留一条。

[V19](../src/main/resources/db/migration/V19__moderation.sql) 中的 CONTENT_REPORT 保存举报者、目标、原因和时间。内容预览在查看时从当前帖子或评论读取，未保存举报时的不可变快照。管理员处理后记录 DECISION、REVIEWER 和 REVIEWED_AT。

## 4. 管理页面的操作入口

| 入口 | 请求 | 行为 |
| --- | --- | --- |
| 待处理举报 | GET /admin | 按最早提交优先展示，每页 15 条 |
| 处理举报 | POST /admin/reports/{id} | dismiss 关闭举报，remove 下架目标 |
| 用户管理 | GET /admin?tab=users | 按名称包含或 GitHub ID 精确查找，已封禁账号优先 |
| 封禁或解封 | POST /admin/users/{id}/ban | 参数 banned=true 或 false，路径中是本地用户主键 |
| 置顶与加精 | POST /admin/posts/{id}/pin 或 feature | 传 active=true 开启，false 取消 |

[ModerationMapper.review](../src/main/java/com/_596/community/mapper/ModerationMapper.java) 的 UPDATE 带有 DECISION IS NULL。两位管理员同时处理同一条举报，只有一位能成功。处理记录与内容下架处在同一事务中，执行失败一起回滚。已经删除的目标仍可在队列关闭举报。

### 删除一条评论

作者删除时验证作者，举报下架时验证管理员。两条路径共用清理步骤。清空正文、标记删除、移除点赞和指向该评论的通知、减少帖子评论数。若根评论下面仍有有效回复，会显示占位并保留入口。编辑评论只修改本人的正文与编辑时间，保留该评论编号、回复关系和计数。

### 删除一整篇帖子

[InteractionService.delete](../src/main/java/com/_596/community/service/InteractionService.java) 锁定有效帖子，验证作者或管理员，把 QUESTION.DELETED 置为 TRUE，移除关联通知。有效性由所有读取入口共同保证。

| 容易遗漏的位置 | 如何验证 |
| --- | --- |
| 首页、分区、热榜、个人列表 | 删帖前后对比总数，搜索原题也找不到 |
| 热门标签与相关推荐 | 删除后不再贡献数量，不再作为候选 |
| 配图与评论 | 直接打开旧图片、评论定位和楼中楼链接，预期 404 |
| 互动与招募 | 用旧页面继续点赞或报名，服务端拒绝 |
| 通知 | 收件箱和未读数不再包含该帖相关消息 |

逻辑删除仍保留帖子、配图和关联数据，便于维持原有外键关系。当前没有提供恢复、永久擦除或审计快照功能，部署前应另行制定保留策略。

## 5. 升级与测试

应用启动时按 Flyway 版本顺序执行。开发时使用热部署，如果运行中实例已经加载了新版本，不要重放迁移或手动修改校验和。正式升级前停掉使用文件库的进程，备份完整 data 目录和对应版本程序。

| 脚本 | 关键变化 |
| --- | --- |
| [V17](../src/main/resources/db/migration/V17__community_actions.sql) | 本地资料、封禁、帖子可见性、置顶、加精、评论编辑、互动、分区、草稿与多图 |
| [V18](../src/main/resources/db/migration/V18__activity_and_teams.sql) | 组队、申请，扩展通知以支持只有帖子没有评论的事件 |
| [V19](../src/main/resources/db/migration/V19__moderation.sql) | 举报队列、审核结果和目标索引 |

V18 先把旧通知复制至新表，从评论取回 POST_ID，保留原 ID、接收人、时间和已读标记，再把下一个自增编号设为最大 ID 加一。评论类通知仍定位到楼层，帖子点赞跳转至操作栏，组队消息跳到申请区。

~~~powershell
.\mvnw.cmd "-Dtest=FeatureTests,CommentMigrationTests" test
.\mvnw.cmd package
~~~

[FeatureTests](../src/test/java/com/_596/community/FeatureTests.java) 用独立内存库和模拟 GitHub 登录检查普通用户越权、重复举报、管理员保护、旧会话封禁、审核与下架。[CommentMigrationTests](../src/test/java/com/_596/community/CommentMigrationTests.java) 先在旧版本写入数据再升级，验证历史评论、标签、通知编号和已读标记。

**建议按断点阅读**　从 SessionInterceptor.preHandle 开始，依次看 ModerationController.review、ModerationService.review、ModerationMapper.review 和 PostCommentService.moderate。第二次提交同一条举报时，观察为什么不会再次减少评论数。

[返回开发手册](README.md)
