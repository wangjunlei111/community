# 12. 如何保存草稿、多张配图和游戏组队

[开发手册](README.md) · [上一篇　搜索与互动](11-discovery.md) · [下一篇　账号与社区管理](13-moderation.md)

> **动手场景**　新建一篇「周末 CS2 组队」，保存草稿，再继续编辑。上传两张截图，勾选组队，已有 4 人，目标 5 人。让两个玩家分别申请，观察队长如何确认最后一个名额。

## 1. 同一份表单有两种提交方式

打开 [publish.html](../src/main/resources/templates/publish.html)，先找到表单的 action，再找到「保存草稿」按钮的 formaction。浏览器根据实际点击的按钮选择提交位置。

| 操作 | 请求 | 是否允许正文为空 | 结果 |
| --- | --- | --- | --- |
| 保存草稿 | POST /drafts | 允许 | 写入本人草稿并打开草稿箱 |
| 继续写 | GET /publish?draft=编号 | 允许 | 恢复草稿内容和同一份提交编号 |
| 删除草稿 | POST /drafts/{id}/delete | 无关 | 仅删除本人对应草稿 |
| 发布 | POST /publish | 不允许 | 完整校验后写入帖子及关联数据 |
| 编辑已发布帖子 | POST /posts/{id}/edit | 不允许 | 检查作者和表单令牌，原帖更新 |

草稿是**手动保存**。保留标题、原始正文、标签、Markdown 开关和最后修改时间。正文已上传的图片地址随 Markdown 一起保存。底部配图文件和组队信息需要在正式发布时选定。编辑已经发布的帖子不会另外生成草稿。

### 为什么草稿不用再生成一个 ID

[PublishController](../src/main/java/com/_596/community/controller/PublishController.java) 首次展示发布页时生成 submissionId。它标识一份表单。第一次保存时，[DraftMapper](../src/main/java/com/_596/community/mapper/DraftMapper.java) 将它作为 DRAFT_ID，和 USER_ID 一起组成主键。

- 同一表单反复保存，MERGE 更新原记录。两个新建标签页各有自己的编号。
- 继续编辑时从当前账号和编号一起查询，别人的编号返回 404。
- 保存草稿允许未写完的标签，最终发布仍经过标签库校验。
- 成功发布时，按新帖作者和相同的编号清理草稿。发布校验失败或事务回滚，原草稿仍在。

submissionId 用于识别同一份内容，表单 token 用于校验会话来源，二者不能互换。

## 2. 多图怎样兼容旧帖子

浏览器的文件输入使用 multiple，同名 image 参数由 Spring 绑定成文件列表。[PostImageService.readAll](../src/main/java/com/_596/community/service/PostImageService.java) 会逐个调用原有 readImage。

| 检查 | 当前规则 |
| --- | --- |
| 数量 | 每帖 0 至 9 张 |
| 大小 | 每张业务上限 5 MB，传输层单文件 6 MB、整次请求 47 MB |
| 类型 | ImageIO 识别并解码 JPEG 或 PNG，忽略用户自报的文件扩展名 |
| 尺寸 | 宽、高分别不超过 4096 像素 |
| 失败 | 任一图片失败，本次不写入帖子。浏览器安全限制要求重新选择本地文件 |

**第一张**用 QUESTION.IMAGE_TYPE 和 IMAGE_KEY 记录类型与存储位置。旧版 IMAGE_CONTENT 仍可读取，详见[第十四章](14-media-search-logs.md)。旧地址 `/posts/42/image` 仍然可用。第二至第九张保存到 POST_IMAGE，主键为 (POST_ID, SLOT)。例如 `/posts/42/image?slot=2` 读取第二张。

卡片查询只取首图是否存在和附图数量，浏览器通过 loading=lazy 按需请求二进制。首图先检查帖子是否可见，其他图片查询直接关联有效帖子。越界、帖子删除或图片不存在时返回 404。

### 编辑时如何决定保留还是覆盖

| 勾选删除 | 上传新图 | 处理 |
| --- | --- | --- |
| 否 | 否 | 保留整组 |
| 否 | 是 | 新选择的全部图片替换整组，按顺序从第一张开始 |
| 是 | 否 | 清空首图和所有附图 |
| 是 | 是 | 返回表单要求明确选择 |

目前编辑粒度为整组。如果只想替换第二张，仍需重选整组图片。

## 3. 发布组队帖为什么要用事务

[TeamService.Recruitment](../src/main/java/com/_596/community/service/TeamService.java) 接收游戏名称、当前人数、目标人数、开始时间、段位要求和招募开关。未勾选时直接返回空，普通帖子不创建 TEAM 记录。

当前人数包含队长以及已有的线下队友。规则为 `1 ≤ 当前人数 < 目标人数 ≤ 100`。游戏名称最多 50 字，段位要求最多 60 字，空白显示「不限」。时间使用服务器本地时区，必须晚于当前时间。

[QuestionService.publishBundle](../src/main/java/com/_596/community/service/QuestionService.java) 上的 @Transactional 把这些操作放在同一个事务中。

~~~text
校验账号、表单、图片、组队参数
  → 写 QUESTION，取回新帖子编号
  → 写 POST_TAG
  → 按顺序写 POST_IMAGE
  → 勾选组队时写 TEAM
  → 清理对应 DRAFT
  → 提交事务
~~~

图片解码在写库前完成，减少事务占用时间。当 TEAM 写入失败时，帖子和图片也会回滚。一个帖子至多有一条 TEAM 记录，队长始终以 QUESTION.CREATOR 为准。编辑普通正文不会重置队伍已有名额，队长可在详情页提前结束招募。

## 4. 从申请到批准

[TeamMapper](../src/main/java/com/_596/community/mapper/TeamMapper.java) 使用 TEAM_APPLICATION 记录报名。主键 (POST_ID, USER_ID) 表示每个账号在一支队伍只有一份申请。普通申请者只能读取自己的状态，队长能读取全部申请。

| 当前状态 | 操作 | 结果 |
| --- | --- | --- |
| 未申请 | 登录玩家点击申请 | pending，队长收到申请通知 |
| pending | 重复提交 | 沿用原记录，不重复通知 |
| pending | 队长同意 | accepted，人数加一，玩家收到结果 |
| pending | 队长拒绝 | declined，人数不变，玩家收到结果 |
| 已满、已到开始时间、队长关闭 | 新申请或继续批准 | 返回 409，阻止增加成员 |

申请只允许提交一次，已拒绝不能在同一招募里重复申请。到达开始时间或手动结束后，尚未处理的申请在页面显示招募结束，不自动变成已加入。

### 两个请求同时抢最后一个名额

假设当前人数是 4，容量是 5。两个浏览器同时点击「同意」。若两个请求都先读到 4，单靠 Java 判断就可能出现名额错误。

1. [TeamController](../src/main/java/com/_596/community/controller/TeamController.java) 把路径中的帖子编号、申请者编号和当前队长身份传给 decide。
2. Service 在事务内先对帖子执行 SELECT ... FOR UPDATE，并验证当前用户是队长。两个请求必须依次取得同一行的锁。
3. 第一个请求确认队伍仍开放，按 STATUS='pending' 更新申请，并在 MEMBERS < CAPACITY 条件下递增人数，最后写入通知。
4. 第二个请求等第一个提交，再读取到 5 人，返回 409。事务内任一步失败都不会留下「申请通过但人数没加」的数据。

该策略只串行化同一篇帖子的写入。极热门的单帖可能有锁等待，后续应先测量，再决定是否缩小锁范围。

## 5. 用测试验证

[FeatureTests](../src/test/java/com/_596/community/FeatureTests.java) 使用模拟 GitHub 身份与真实本地 HTTP 请求。

~~~powershell
.\mvnw.cmd "-Dtest=FeatureTests" test
~~~

- draftsBoardsAndTeamWorkflow 检查跨账号读取、表单恢复、成功发布清草稿、报名、审批、通知与满员。
- galleryAndTagSearch 用真实 multipart 请求上传两个 PNG，检查第二张能否访问以及删帖后两张是否都不可见。
- oneRemainingSeatCannotBeAllocatedTwice 用两个线程在同一屏障处等待，再一起提交。断言一个 302、一个 409、一个通过记录、一条结果通知。

[下一篇　账号与社区管理](13-moderation.md)
