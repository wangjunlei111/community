# 2. 设计表、写迁移，再让 MyBatis 读写数据

[学习目录](README.md) · 上一章 [从空目录到第一张网页](01-start.md)

先画出一条业务关系。一个 GitHub 用户在本站有一条本地账号记录。账号可以发表多个帖子，一个帖子可以有多条评论，一条评论还可以指向同帖中的另一条评论。

~~~mermaid
erDiagram
    USER ||--o{ QUESTION : creates
    USER ||--o{ POST_COMMENT : writes
    QUESTION ||--o{ POST_COMMENT : contains
    POST_COMMENT o|--o{ POST_COMMENT : parent
    POST_COMMENT ||--o{ COMMENT_LIKE : receives
    USER ||--o{ COMMENT_LIKE : likes
    QUESTION ||--o{ POST_VIEW_WINDOW : tracks
~~~

## 1. 三种 ID 最容易混淆

下面的数字只用于演示。假设 GitHub 用户 ID 为 `596`，首次登录后本地账号主键是 `7`，发表的帖子主键是 `42`。

| 字段 | 示例值 | 负责回答的问题 |
| --- | --- | --- |
| `GithubUser.id` | 596 | GitHub 认为我是谁 |
| `"user".ACCOUNT_ID` | 字符串 '596' | 本地账号对应哪个 GitHub 身份 |
| `"user".ID` | 7 | 本地表如何唯一标识这一行 |
| `QUESTION.ID` | 42 | 打开哪篇帖子 |
| `QUESTION.CREATOR` | 7 | 哪一行本地用户创建了帖子 |
| `POST_COMMENT.POST_ID` | 42 | 评论在哪个帖子下 |
| `POST_COMMENT.AUTHOR_ID` | 7 | 谁写了评论 |
| `POST_COMMENT.REPLY_TO_ID` | NULL 或评论 ID | 直接回复了谁 |

如果把 GitHub 的 596 直接写进 CREATOR，可能违反外键，也可能碰巧引用了另一位本地用户。

当前代码在 INSERT … SELECT 中先按 ACCOUNT_ID 找本地主键。查权限时从帖子关联回用户表，再用 ACCOUNT_ID 比较登录人的 GitHub ID。

## 2. 建立第一份数据源

~~~properties
spring.datasource.url=jdbc:h2:file:./data/community
spring.datasource.driver-class-name=org.h2.Driver
spring.datasource.username=sa
spring.datasource.hikari.maximum-pool-size=5
spring.datasource.hikari.minimum-idle=1
spring.datasource.hikari.connection-timeout=30000
~~~

密码按实际本地配置填写。HikariCP 复用连接，最多 5 个连接意味着一旦 5 个都在忙，新任务可能要等待。30000 毫秒是申请连接的等待上限。长时间占用连接会让其他请求排队，所以图片解码和 GitHub 网络请求应尽量在数据库事务外进行。

在 IDEA 的 Database 工具窗口选择 H2，使用同一数据库文件的绝对路径。JDBC URL 不加 `.mv.db` 后缀。

文件模式下应用可能已经独占打开数据库，先停止应用再连接，检查完断开 IDE 连接再启动。连接到一个拼错的路径可能会新建空库，检查已有库时可以在 URL 后加 `;IFEXISTS=TRUE`。

## 3. 为什么要用 Flyway

在空项目中从 `V1__create_user_table.sql` 开始。版本号后有两个下划线。第一次启动按数字顺序应用，后续启动通过历史表判断哪些版本已经执行。已经在共享环境执行过的 SQL 要保留，修改结构用下一份迁移。不要为了消除校验报错直接删库。

| 版本 | 引入的结构 | 产品需求 |
| --- | --- | --- |
| V1、V2 | 小写带引号的 `"user"`，增加 BIO | 登录与简介 |
| V3、V4 | QUESTION，SUBMISSION_ID 和唯一约束 | 发帖和重试去重 |
| V5、V6 | 评论、阅读、关注计数，头像 URL | 卡片展示 |
| V7 | IMAGE_TYPE 与 IMAGE_CONTENT | 单张配图 |
| V8、V9 | POST_COMMENT 与 REPLY_TO_ID | 顶层评论和回复 |
| V10 | EDITED_AT | 展示已编辑 |
| V11 | POST_VIEW_WINDOW 与清理索引 | 阅读量时间窗口 |
| V12 | 排序、标签、账号索引和评论提交 UUID | 减少扫描并处理重复提交 |
| V13 | ROOT_ID、DELETED、COMMENT_LIKE、串内索引 | 按需展开、保留有效回复、点赞去重 |
| V14 | TAG、POST_TAG | 历史标签拆分、组合筛选和推荐 |
| V15 | NOTIFICATION | 收件箱、未读统计与重复通知约束 |
| V16 | QUESTION.MARKDOWN | 旧帖默认纯文本，新帖可选 Markdown |

V14 至 V16 的示例与验证见[第十章](10-community.md)。

| 后续迁移 | 数据结构 | 用途 |
| --- | --- | --- |
| V17 | POST_ACTION、GAME_BOARD、BOARD_FOLLOW、POST_IMAGE、DRAFT 与账号、帖子、评论字段 | [发现与互动](11-discovery.md) |
| V18 | NOTIFICATION、TEAM、TEAM_APPLICATION | [组队与消息](12-publishing-teams.md) |
| V19 | CONTENT_REPORT | [举报与管理](13-moderation.md) |
| V20 | IMAGE_KEY、INLINE_IMAGE 与 INLINE_USAGE | [图片存储与权限](14-media-search-logs.md) |

### 升级已有讨论

先备份旧库，再在副本启动应用。V13 从每条一级评论开始，沿同帖父子关系回填根 ID。旧评论默认未删除，一级评论的 ROOT_ID 保持为空。以后新回复写入时直接从父节点取得根，不需要反复递归。

以下检查应返回零行。若发现孤立回复，先核实原始父子关系，避免擅自把它们挂到其他帖子。

~~~sql
SELECT c.ID, c.POST_ID, c.ROOT_ID
FROM POST_COMMENT c LEFT JOIN POST_COMMENT root ON root.ID = c.ROOT_ID
WHERE c.REPLY_TO_ID IS NOT NULL
  AND (root.ID IS NULL OR root.POST_ID <> c.POST_ID OR root.REPLY_TO_ID IS NOT NULL);
~~~

在数据库控制台做只读检查。

~~~sql
SELECT "version", "description", "success"
FROM "flyway_schema_history" ORDER BY "installed_rank";

SELECT q.ID, q.TITLE, q.CREATOR, u.ACCOUNT_ID, u.NAME
FROM QUESTION q JOIN "user" u ON u.ID = q.CREATOR
ORDER BY q.ID DESC FETCH FIRST 10 ROWS ONLY;
~~~

`"user"` 创建时使用了引号，大小写有意义。Spring Session 的会话表由 `spring.session.jdbc.initialize-schema` 管理，与业务迁移分别理解。

## 4. 实现第一个 Mapper

先做一个只读查询，验证应用能连上数据库。下面是 QuestionMapper 实际使用的简单查询。

~~~java
@Select("SELECT COMMENT_COUNT FROM QUESTION WHERE ID = #{id}")
long findCommentCount(@Param("id") long id);
~~~

接口上的 `@Mapper` 让 MyBatis 创建代理对象。`@Param` 给方法参数绑定 SQL 名称，`#{id}` 变成预编译参数。

调用方法时代理取连接、绑定参数、执行并映射结果。用户输入不要通过字符串拼接嵌进 SQL。这里用原始类型 long，调用方在前面已经检查目标存在；查询可能没有一行时要考虑 Long 或对象返回值。

进阶时先打开 QuestionMapper.POST_QUERY，再对照 QuestionFeedItem 的 record 构造参数。查询返回字段的顺序、类型和可空性都要匹配。

`u.ACCOUNT_ID` 会传给 `authorAccountId`，`q.IMAGE_TYPE IS NOT NULL` 产生布尔值。新增列时不要随手调整 SELECT 顺序，先写一条同时断言作者、配图和计数的测试。

## 5. 如何使用 MyBatis Generator

当前生成范围由 [generatorConfig.xml](../src/main/mybatis/generatorConfig.xml) 限定。`UserCrudMapper` 和 `User` 提供用户基础操作。

`PostAttachmentMapper` 和 `PostAttachment` 只映射 QUESTION 中 ID、图片类型、图片字节。其余动态筛选、讨论串查询、MERGE 和权限 SQL 保留在手写 Mapper 中。

~~~powershell
git status --short
.\mvnw.cmd -Pmybatis-generator flyway:migrate mybatis-generator:generate
git diff -- src/main/java/com/_596/community/generated
.\mvnw.cmd test
~~~

这个 Maven profile 在 `target/mbg-schema` 创建专用 H2 库，先运行迁移，再从它的元数据生成源码。配置开启 overwrite，执行前应确认生成目录没有需要保留的手写修改。生成后检查新增和未跟踪文件。普通启动无需每次运行生成器。

**练习** 只在学习分支设计一个新的可空用户字段。先写下一版本迁移，再生成 User，检查字段和基础 Mapper，最后决定登录写入、资料 DTO 与模板是否需要同步。若字段属于 POST_COMMENT，现有生成配置并未覆盖该表，要直接调整手写 SQL。

## 源码索引

- [QuestionMapper.java](../src/main/java/com/_596/community/mapper/QuestionMapper.java)
- [UserMapper.java](../src/main/java/com/_596/community/mapper/UserMapper.java)
- [QuestionFeedItem.java](../src/main/java/com/_596/community/dto/QuestionFeedItem.java)
- [UserCrudMapper.java](../src/main/java/com/_596/community/generated/mapper/UserCrudMapper.java)
- [PostAttachmentMapper.java](../src/main/java/com/_596/community/generated/mapper/PostAttachmentMapper.java)
- [migration](../src/main/resources/db/migration)

---

[返回目录](README.md) · 下一章 [GitHub 登录、会话和访问权限](03-login.md)
