# 10. 从一篇攻略看标签、通知与 Markdown

[开发手册](README.md) / [发布流程](04-publish.md) / [评论定位](06-comments.md)

假设小林发布《CS2 烟雾弹练习》，选择 **CS2、攻略、PC**。小周在帖子下留言，小林再回复小周。沿这条路径，可以看到同一篇帖子如何进入推荐、触发通知，并在列表和详情页呈现不同的正文。

| 想看什么 | 从哪里开始 | 关键数据 |
| --- | --- | --- |
| 为什么两篇帖子相关 | [TagMapper.related](../src/main/java/com/_596/community/mapper/TagMapper.java) | 共同标签的权重之和 |
| 谁会收到消息 | [PostCommentService](../src/main/java/com/_596/community/service/PostCommentService.java) | 当前评论、直接回复目标、操作者 |
| 为什么预览和详情一致 | [MarkdownService](../src/main/java/com/_596/community/service/MarkdownService.java) | 正文原文、格式开关、允许输出的 HTML |

## 第一阶段　让标签可以组合查询

### 1. 为什么需要三张表

旧版把标签放进 QUESTION.TAG。一旦整列内容是 `CS2,攻略,PC`，直接写 `TAG = '攻略'` 就查不到它。模糊匹配又可能把 PC 和其他包含 PC 的词混在一起。

[V14](../src/main/resources/db/migration/V14__tags.sql) 引入两个新表。用示例编号看这三处数据。

| 表 | 示例 | 负责什么 |
| --- | --- | --- |
| QUESTION | 42，CS2,攻略,PC | 保存正文和便于编辑回填的标签字符串 |
| TAG | 1，CS2，热门游戏，10 | 记录每个名称的分类与权重 |
| POST_TAG | (42, 1) | 说明帖子 42 选中了标签 1 |

POST_TAG 的组合主键阻止同一篇帖子重复关联同一个标签。反向索引按 TAG_ID、POST_ID 排列，便于从标签找到帖子。迁移脚本按中英文逗号拆分旧值、去空白、忽略大小写匹配，未收录的名称进入「历史标签」。旧数据如果超过五个，迁移保留关联，再次编辑时需要精简到五个以内。

### 2. 从点击到保存

1. [PublishController](../src/main/java/com/_596/community/controller/PublishController.java) 读取分类并放进 tagGroups。[发布模板](../src/main/resources/templates/publish.html) 生成分类按钮和标签面板。
2. [tags.js](../src/main/resources/static/js/tags.js) 根据输入框恢复选中状态。再次点击同一个标签会取消选择。提交时仍使用原来的 tag 字段。
3. [TagService.normalize](../src/main/java/com/_596/community/service/TagService.java) 把 `cs2，攻略,CS2` 规范成 `CS2,攻略`。输入框可以手改，所以服务器还要检查标签库和数量。校验失败回到原表单，保留标题、正文、标签与格式。
4. [QuestionService](../src/main/java/com/_596/community/service/QuestionService.java) 开启事务。发布时 H2 的 FINAL TABLE 取回新帖 ID，再批量写关联。编辑时先按帖子 ID 和作者更新，成功后清除旧关联、写入新集合。任一步数据库操作失败，整次写入回滚。清空标签时只删除原关联。

### 3. 筛选和推荐采用两套规则

首页打开 `/?tag=CS2,攻略`，每个标签生成一个 EXISTS 条件，各条件用 AND 连接。只选 CS2 的帖子不在结果里。列表和总数共用 POST_FILTER，这样翻页时不会出现总数与内容对不上的情况。热门标签按每个标签关联的帖子数排前六。

详情页推荐允许只命中一部分标签。把 POST_TAG 关联自身，左边固定帖子 42，右边寻找具有相同 TAG_ID 的其他帖子，排除自身后按候选帖子分组求和。

| 候选帖 | 共同标签 | 得分 |
| --- | --- | ---: |
| CS2 灵敏度设置 | CS2、PC | 11 |
| CS2 赛事讨论 | CS2 | 10 |
| 另一款游戏的攻略 | 攻略、PC | 3 |

游戏名称权重 10，类型 3，讨论分类、硬件、优惠各 2，平台和历史标签各 1。同分按发布时间、帖子 ID 倒序，最多五篇。无结果时隐藏侧栏。权重是当前产品选择，可通过后续迁移调整 TAG.WEIGHT。

## 第二阶段　把互动变成收件人的消息

### 1. 先确定收件人

| 操作 | 接收者 | 点击后定位 |
| --- | --- | --- |
| 小周评论小林的帖子 | 帖主小林 | 小周的新评论 |
| 小林回复小周 | 被直接回复的小周 | 小林的新回复 |
| 第三人继续回复小林 | 小林 | 第三人的新回复 |
| 小周给小林的评论点赞 | 评论作者小林 | 被赞的评论 |

楼中楼用 REPLY_TO_ID 找收件人，ROOT_ID 仅决定在哪一串展示。自己回复自己、给自己点赞都不通知。个人中心「我的消息」按实际接收人查询，也包含在别人帖子里收到的回复。侧栏和导航铃铛共用未读数，每 30 秒刷新一次，页面重新可见时也会刷新。

### 2. 怎样保证不重复、不越权

- **评论重试**　[PostCommentService.add](../src/main/java/com/_596/community/service/PostCommentService.java) 只有在成功插入后才更新计数并发通知。重复提交命中原记录就直接返回。评论、计数、通知共用事务。
- **重复点赞**　先锁住评论行，再写点赞关系。[NotificationMapper](../src/main/java/com/_596/community/mapper/NotificationMapper.java) 只在通知不存在时插入，[V15](../src/main/resources/db/migration/V15__notifications.sql) 另有评论、类型、操作者联合唯一约束。重复点赞不会把已读消息重新变成未读。取消赞会撤回通知，重新点赞会产生新通知。删除评论会清理指向该评论的消息。
- **接收者权限**　[NotificationController](../src/main/java/com/_596/community/controller/NotificationController.java) 从 Session 取 GitHub 账号，SQL 映射到本地用户 ID。查询和更新都限制接收人。知道其他人的通知编号也打不开。修改已读状态用 POST，同时校验表单令牌。

### 3. 从导航铃铛跳回楼层

[notifications.js](../src/main/resources/static/js/notifications.js) 在登录页面读取 `GET /notifications/unread`，可见页面每 30 秒查询一次，切回页面时刷新。未读为零时清空徽章。轮询只获取数量，消息列表在打开或刷新时查询。

[消息页](../src/main/resources/templates/notifications.html) 支持全部、回复、点赞、关注、组队，每页 10 条。打开列表不会批量标为已读。点击一条后，请求依次经过以下位置。

~~~text
POST /notifications/8/open
  → 校验令牌，按当前收件人读取并标记消息 8
  → GET /posts/42/comments/105
  → GET /posts/42?focus=105#comment-105
  → 找根评论，计算两层页码，展开并高亮
~~~

「全部已读」作用于当前账号的全部分类。迁移不会把历史互动补发成新通知。

## 第三阶段　同一份原文，三种展示方式

[V16](../src/main/resources/db/migration/V16__post_markdown.sql) 增加 MARKDOWN，数据库默认 false。旧帖子里的星号和井号继续原样显示。新建页面默认勾选 Markdown，可以关掉。编辑时从数据库恢复开关和原文，Markdown 保留开头缩进与末尾空格。

试着在发布页输入下面这段文字，点击「实时预览」。

~~~markdown
## 练习计划

**第一轮** 先熟悉地图。

| 项目 | 时间 |
| --- | --- |
| 跑图 | 10 分钟 |
| 复盘 | 5 分钟 |
~~~

[editor.js](../src/main/resources/static/js/editor.js) 把工具栏标记插入光标或选区，预览开启时等待输入停顿 350 毫秒再请求 `POST /publish/preview`。新输入会取消旧请求，避免较早的结果覆盖较新的内容。预览只渲染，不保存数据库。

| 场景 | 处理过程 |
| --- | --- |
| 预览、详情 | CommonMark 解析并支持表格，转义原生 HTML，过滤链接，再由 jsoup 仅保留允许的元素和属性 |
| 首页、我的帖子 | 提取纯文本摘要，最长 260 字，点击标题查看完整排版 |
| 编辑 | textarea 使用 th:text 回填原始语法，避免把生成的 HTML 存回数据库 |

[post-card.html](../src/main/resources/templates/post-card.html) 中的 th:utext 只能接收经过 MarkdownService.html 处理的结果。直接传入用户原文会绕过 Thymeleaf 的默认转义。链接只允许 HTTP 和 HTTPS，外部 Markdown 图片不渲染，正文图片允许使用[站内上传地址](14-media-search-logs.md)，支持 JPG 和 PNG。

## 本地验证与排错

本章说明 V14 至 V16。当前代码启动时会继续执行到 V20，升级注意事项见[第十四章](14-media-search-logs.md)。不要修改已运行的旧脚本。若需回退，使用匹配的旧程序与升级前的数据库副本。

~~~powershell
.\mvnw.cmd "-Dtest=CommentMigrationTests,DiscussionTests" test
.\mvnw.cmd package
~~~

1. 发布三篇不同标签的帖子，按示例比较推荐顺序。编辑移除共同标签，确认推荐消失。若结果不对，先检查 POST_TAG 中的行，再查 TAG.WEIGHT。
2. 用两个浏览器配置文件分别登录，发评论、回复、点赞。打开消息并确认跳到对应楼层。若数字不对，先区分个人中心总量和导航未读数，再看浏览器网络面板的 unread 响应。
3. 发布上面的表格，对比预览、详情和首页。编辑后关闭 Markdown，确认井号和星号按原文显示。若样式不同，检查 QUESTION.MARKDOWN 和预览响应。

[迁移测试](../src/test/java/com/_596/community/CommentMigrationTests.java) 从 V12 数据升级，检查历史关系。[互动测试](../src/test/java/com/_596/community/DiscussionTests.java) 用内存 H2、本地 HTTP 和模拟 GitHub 授权验证三阶段行为。

[返回开发手册](README.md)
