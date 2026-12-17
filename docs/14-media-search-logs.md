# 14. 多词搜索、正文图片与请求日志

[开发手册](README.md) · [上一篇　账号与社区管理](13-moderation.md)

> **动手路线**　登录后发一篇「周末联机攻略」，在两段文字中间粘贴截图。保存草稿，用无痕窗口检查图片权限。正式发布后搜索「联机 攻略」，最后通过浏览器响应头找到这次搜索的日志。

## 1. 为什么搜两个词时这篇帖子排在前面

导航栏把搜索词放进 GET 请求的 `q` 参数。试着访问 `/?q=联机%20攻略&sort=hot`。空格将输入分成两个词，任意一个出现在标题或正文中，帖子就有资格进入结果集。

| 标题及正文中的内容 | 命中词数 | 结果 |
| --- | ---: | --- |
| 周末联机攻略 | 2 | 排在仅命中一个词的帖子之前 |
| 联机，今晚继续联机 | 1 | 重复出现同一个词只计一次 |
| 手柄选购攻略 | 1 | 与上一条同分，再比较置顶和热度 |
| 手柄测评 | 0 | 排除 |

1. [QuestionService.search](../src/main/java/com/_596/community/service/QuestionService.java) 校验输入长度和词数。查询最多 100 个字符、10 个不同词。[FeedFilter.terms](../src/main/java/com/_596/community/dto/FeedFilter.java) 去掉两端空白、统一小写，按连续空白切分后去重。输入 `CS2 cs2` 只产生一个词。连续中文不会自动分词。
2. [QuestionMapper](../src/main/java/com/_596/community/mapper/QuestionMapper.java) 用 MyBatis 的 foreach 生成多组条件。每组用 LOCATE 在小写标题或正文里找字面量。绑定参数让百分号、下划线也可以按原字符搜索。所有词的 OR 条件括在一起，再与未删除、分区和标签等条件做 AND。列表和总数共用筛选条件，翻页时两者口径一致。
3. 多词查询为每个词生成一个 CASE 表达式，把命中记为 1，未命中记为 0。数据库先对总分降序排列，再按原来的置顶、排序方式、时间和编号决定顺序，最后分页。单词查询不需要计算分数。
4. [MarkdownService](../src/main/java/com/_596/community/service/MarkdownService.java) 尽量截取命中处附近的可见文字。[search.js](../src/main/resources/static/js/search.js) 在页面上标记命中词。搜索针对正文原文，因此仅在链接地址中命中的词可能没有可见高亮。

可以把两词排序理解为下面这段伪代码。

~~~text
分数 = (标题或正文包含“联机” ? 1 : 0)
     + (标题或正文包含“攻略” ? 1 : 0)
保留分数大于 0 且满足其他筛选条件的帖子
按分数降序，再应用原列表的排序和分页
~~~

这种查询不需要额外搜索服务。代价是数据库要逐项检查文本。数据量增大后，可以先通过慢请求日志找到具体查询，再检查执行计划。

## 2. 一张截图如何出现在两段文字之间

发布页有两种图片入口。**正文图片**在编辑时就上传，位置由 Markdown 决定。**底部配图**在提交表单时按顺序上传。两组各自最多 9 张，正文按不同图片编号计数。

| 操作 | 处理位置 | 关键结果 |
| --- | --- | --- |
| 打开 Markdown，选图、粘贴或拖入文件 | [editor.js](../src/main/resources/static/js/editor.js) | 保留输入框选区，将文件与表单令牌放进 FormData |
| POST /publish/images | [MediaController](../src/main/java/com/_596/community/controller/MediaController.java) | 校验登录状态与发布令牌，拒绝空文件 |
| 校验图片 | [PostImageService](../src/main/java/com/_596/community/service/PostImageService.java) | 校验真实图片格式与尺寸，支持 JPEG、PNG，单张不超过 5 MB，宽高各不超过 4096 像素 |
| 保存并返回地址 | [InlineImageService](../src/main/java/com/_596/community/service/InlineImageService.java) | 记录上传者、类型、存储键，返回站内地址 |
| 插入并预览 | [editor.js](../src/main/resources/static/js/editor.js) | 在选区写入图片语法，刷新预览，恢复编辑与提交按钮 |

例如在“第一步”和“第二步”之间插入图片，保存的正文形如下面这样。实际编号由服务器生成。

~~~markdown
第一步，打开游戏设置。

![图片](/media/81c50d02-bc1c-49d8-8493-e17e765d2970)

第二步，选择联机模式。
~~~

上传过程中暂时锁定编辑区，避免等待网络时光标移动导致插错位置，也避免地址还没返回就提交帖子。页面里的 Markdown 源码始终保留站内地址。渲染时转义原始 HTML，再通过白名单清理生成结果，只允许符合站内图片路径格式的图片。不要把用户原文直接传给 th:utext。

### 上传成功后，为什么别人还打不开图片

[V20](../src/main/resources/db/migration/V20__media.sql) 用两张表区分“谁上传了文件”和“哪篇帖子正在使用文件”。

- **INLINE_IMAGE** 保存图片编号、上传者站内 ID、MIME、存储键与创建时间。保存草稿只需保留正文中的地址。
- **INLINE_USAGE** 保存帖子和图片的关联。同一张图片可以出现在作者的多篇帖子中。

发布前，valid 根据账号核对图片所有权，便于校验失败时回填。正式保存时，bind 先清除该帖旧关联，再通过帖子作者与上传者的站内 ID 匹配写入新关联。这一步和帖子变更在同一个事务里，失败会回滚。关闭 Markdown 时不再建立图片关联。

每次请求 `GET /media/{id}`，服务端都检查访问者是否为上传者，或是否存在引用该图的未删除帖子。两项都不满足就返回 404。移除最后一处公开引用后，新的匿名请求将无法查看原图。已经下载的副本无法收回，已经签发的临时链接也可能在过期前继续有效。

**注意**　未发布的草稿也可能依赖图片。当前不会自动删除未被帖子引用的正文图片，清理前要同时核对草稿和公开引用。

## 3. 图片存在哪里，数据库回滚时怎么办

[MediaStore](../src/main/java/com/_596/community/storage/MediaStore.java) 通过 [StorageProvider](../src/main/java/com/_596/community/storage/StorageProvider.java) 调用存储实现。写入时按配置选择目标，读取时按数据库键的前缀选择来源。例如 `local/编号` 指向本地文件，`s3/编号` 指向桶中的对象。切换目标并不会改写已有键。

默认使用 [LocalStorage](../src/main/java/com/_596/community/storage/LocalStorage.java)，目录为运行工作目录下的 `data/media`。部署时请把数据库和图片目录一起持久化、备份与恢复。更换 IDEA 工作目录前检查相对路径，也可以用 `community.media.directory` 指定固定目录。

[GalleryService](../src/main/java/com/_596/community/service/GalleryService.java) 管理底部配图。首图元数据在 QUESTION，后续图片在 POST_IMAGE。原来的 `/posts/42/image?slot=2` 仍然可用。记录没有 IMAGE_KEY 时，读取旧数据库中的二进制数据。

文件系统与 S3 不会跟着 JDBC 一起回滚。MediaStore 在事务完成时根据结果执行补偿。

| 场景 | 为什么这样处理 |
| --- | --- |
| 新图片写入后，帖子保存失败 | 回滚后删除新文件，减少孤立对象 |
| 替换旧配图后提交成功 | 这时才删除旧文件，避免回滚后原帖丢图 |
| 清理操作失败 | 搜索日志中的 `media.cleanup`，核对键及数据库引用后再处理 |

这是尽力补偿。进程突然退出或存储服务不可用时仍可能留下孤立文件。

### 可选配置：私有 S3 或兼容服务

在 IDEA 的运行配置中设置下列环境变量。示例桶名需要替换成已创建的私有桶。默认本地模式无需任何云服务。

~~~properties
COMMUNITY_MEDIA_PROVIDER=s3
COMMUNITY_MEDIA_S3_BUCKET=your-private-bucket
COMMUNITY_MEDIA_S3_REGION=us-east-1
COMMUNITY_MEDIA_S3_SECONDS=300
~~~

[S3Storage](../src/main/java/com/_596/community/storage/S3Storage.java) 使用 AWS SDK 默认凭据链。可用运行角色或环境变量 `AWS_ACCESS_KEY_ID` 和 `AWS_SECRET_ACCESS_KEY`。仅给目标对象必要的读取、写入、删除权限，不要把密钥放进 Git。使用 MinIO 等兼容服务时，另设 `COMMUNITY_MEDIA_S3_ENDPOINT`，例如本机测试用的 `http://localhost:9000`。服务端和浏览器都要能访问该地址。

鉴权通过后，应用返回 302，浏览器再向存储服务请求临时签名地址。有效期默认 300 秒，可设为 1 至 3600 秒。不要把带签名的完整地址写进正文、日志或截图。

### 旧配图怎样安全迁移

Flyway 自动执行 V20 的结构变更。**批量搬运旧图片默认关闭**，日常使用无需启动迁移。

1. 停止旧实例，备份 H2 文件和图片目录，保留原存储配置。先在副本上演练，确认目标端可写、可读并有足够容量。
2. 配置目标存储，保留源存储的读取能力。给执行迁移的实例临时设置 `COMMUNITY_MEDIA_MIGRATE=true`，在维护窗口启动。
3. [MediaMigration](../src/main/java/com/_596/community/service/MediaMigration.java) 每批最多找 50 个待处理的未删除帖子。每帖独立加锁，在事务内读取旧内容、写入目标、读回并逐字节比较。验证通过后才更新键并清空旧二进制列。
4. 搜索 `media.migrate`，抽查首图、附图与编辑操作。失败时先修复原因再重启，已经使用目标前缀的图片会跳过。此前完成的帖子已经提交。
5. 完成后移除迁移开关并正常启动。跨存储复制保留旧对象。正文图片不在批量迁移范围内，仍按原键访问。确认所有依赖前不要下线源存储。需要完整回退时，停机并恢复同一时间点的程序、数据库和文件备份。

## 4. 从浏览器定位一次慢请求

1. 按 F12 打开网络面板，搜索两个词，选中首页文档请求，复制响应头 `X-Trace-Id`。
2. 在项目运行目录执行下面的 PowerShell 命令，将示例文字换成实际编号。

~~~powershell
Select-String -Path .\logs\community.log -SimpleMatch '复制的请求编号'
~~~

3. [TraceFilter](../src/main/java/com/_596/community/interceptor/TraceFilter.java) 为请求生成 UUID，放入日志上下文 MDC。请求处理结束时记录方法、路由模板、状态码和耗时。达到 1000 毫秒记为 WARN。离开作用域时清除编号，防止线程复用导致串号。
4. 同一请求线程上的业务日志可按编号关联。排查发帖失败时，先看上传记录，再找帖子保存日志或异常堆栈。请求摘要使用路由模板，避免把 OAuth 回调参数直接记入日志。
5. 如需观察 MyBatis 查询，开发环境设置 `SPRING_PROFILES_ACTIVE=dev`。[SqlTemplateLogger](../src/main/java/com/_596/community/interceptor/SqlTemplateLogger.java) 在 prepare 阶段打印带占位符的 SQL 模板，省略绑定参数。它不覆盖 JdbcTemplate，也不单独计量 SQL 执行时间。

[日志配置](../src/main/resources/application.properties) 将日志写到 `logs/community.log`。归档单文件上限 50 MB，保留 15 个历史周期，归档总量上限 1 GB。生产环境注意限制日志目录访问权限。

## 5. 页面复用与验收

[footer.html](../src/main/resources/templates/footer.html) 集中维护年份、社区首页、GitHub 和反馈入口。首页、详情、发布、个人中心、通知、管理和错误页用同一个 Thymeleaf 片段。修改链接后只需维护这一处。

| 验收场景 | 预期结果 |
| --- | --- |
| 搜索两个不同词，再重复输入其中一个词 | 双词命中优先，重复词不加分，翻页保留条件 |
| 在两段文字之间选图、粘贴、拖图 | 插入位置正确，上传结束后能继续编辑 |
| 无痕窗口打开草稿图片，再发布、移除引用 | 依次得到 404、可查看、404，前提是没有其他公开引用 |
| 查看旧帖首图和附图，在副本上重复执行迁移 | 图片内容一致，已完成的数据不会重复搬运 |
| 使用私有桶 | 站内地址鉴权后跳转，过期后重新访问站内地址获得新签名 |

自动化测试入口包括 [FeatureTests](../src/test/java/com/_596/community/FeatureTests.java)、[CommunityApplicationTests](../src/test/java/com/_596/community/CommunityApplicationTests.java) 和 [StorageTests](../src/test/java/com/_596/community/StorageTests.java)。存储测试通过本地模拟服务验证 SDK 请求和签名，正式接入仍需对真实桶的权限、网络与浏览器访问做联调。
