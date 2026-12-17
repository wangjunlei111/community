# 11. 从搜索结果到「我的关注」

[开发手册](README.md) · [上一篇　标签与消息](10-community.md) · [下一篇　发帖与组队](12-publishing-teams.md)

> **练习路线**　先打开 `/?q=攻略&tag=PC&sort=hot`，点进一篇帖子，再用第二个账号回复。沿着这条路径分别观察「搜索条件」「用户关系」「消息」三类数据。

## 1. 搜索是怎样送到数据库的

之前导航栏只有输入框，没有提交参数名。[navigation.html](../src/main/resources/templates/navigation.html) 现在使用 GET 表单，关键词的字段名为 `q`。即使从个人中心发起搜索，目标也是首页。浏览器会编码中文、空格和特殊字符。

| 地址参数 | 例子 | 在列表里的作用 |
| --- | --- | --- |
| q | 攻略 | 标题或正文命中任一词，忽略大小写，最多 100 字、10 个不同词 |
| tag | PC,联机 | 两个标签必须同时具备，最多选五个 |
| board | 1 | 只读这个分区关联的帖子，编号取自数据库 |
| sort | new / hot / featured | 最新、热门或只看精华 |
| page | 2 | 每页十篇，越界时取有效页 |

[入口控制器](../src/main/java/com/_596/community/controller/IndexController.java) 校验分区、准备页面数据。[QuestionService.search](../src/main/java/com/_596/community/service/QuestionService.java) 规范参数，把条件装进 [FeedFilter](../src/main/java/com/_596/community/dto/FeedFilter.java)。[QuestionMapper](../src/main/java/com/_596/community/mapper/QuestionMapper.java) 用同一段 POST_FILTER 生成总数查询和列表查询。

~~~sql
WHERE NOT q.DELETED
  AND (LOCATE(#{term}, LOWER(q.TITLE)) > 0
    OR LOCATE(#{term}, LOWER(q.DESCRIPTION)) > 0)
~~~

上面是单词查询的简化形式。多个词用 OR 连接，先按命中的不同词数降序，再按下表的规则排序。详见[分词与排序示例](14-media-search-logs.md)。括号保证「标题或正文」这个条件整体参与 AND。去掉括号会让一部分正文命中的帖子绕过其他条件。使用绑定参数和 LOCATE 后，输入 `50%` 就匹配字面量 50%，百分号和下划线不会充当通配符。

搜索范围是标题与正文的原文，包括 Markdown 语法。它适合目前的数据量，没有中文分词和相关性检索。内容量上升后，可先对实际查询执行 EXPLAIN，观察扫描行数再决定是否引入全文索引。

### 翻页与高亮

- 改搜索词会回到第一页，搜索框保留分区、排序和标签，分页链接保留全部筛选条件。
- [search.js](../src/main/resources/static/js/search.js) 把查询词按 Unicode 码点转成字面匹配模式，只处理帖子标题、正文和摘要。用文本节点和 mark 元素拼接结果，避免执行用户输入的标签。
- 长 Markdown 帖子优先截取命中位置附近的纯文本。若关键词仅出现在链接地址或 Markdown 标记中，原文可以命中，可见摘要里可能没有可高亮的文字。

## 2. 一个游戏分区对应什么

[V17](../src/main/resources/db/migration/V17__community_actions.sql) 将游戏标签和部分常用主题登记为 GAME_BOARD。主键 TAG_ID 直接引用 TAG.ID，INTRO 是分区介绍。分区与普通标签共享 POST_TAG，因此一篇同时选择 CS2 和 Steam 的帖子能进入两个分区。

~~~text
点击 CS2 → GET /?board=游戏标签编号
         → 查 GAME_BOARD 和 TAG，确认分区存在
         → 查 POST_TAG，要求候选帖子关联这个编号
         → 在同一范围展示讨论、介绍、关注人数和近一天热门
~~~

从分区内点击「发布帖子」会预填对应标签。作者可以改掉它，最终归属以保存时的标签为准。组队表里的游戏名只描述招募，归入分区仍要选择相应标签。

关注分区写入 BOARD_FOLLOW，联合主键是分区与用户。个人中心「我的关注」顶部会显示已关注分区。**关注分区方便再次访问，关注具体帖子才会收到评论提醒。**

## 3. 排名为什么会变化

[QuestionMapper.SCORE](../src/main/java/com/_596/community/mapper/QuestionMapper.java) 按查询时的真实互动计算，不用定时任务刷新榜单。

~~~text
基础分 = 阅读量 + 评论量 × 5 + 帖子点赞 × 3 + 收藏 × 8
已过天数 = 向下取整(max(0, 当前毫秒 - 发布毫秒) / 86400000)
热度 = 基础分 / (1 + 已过天数)
~~~

例如一篇帖子有 40 次阅读、3 条评论、4 个赞和 1 次收藏，基础分为 75。发布未满一天得 75，满一天得 37.5，满两天得 25。权重与衰减周期是当前产品设置，可以在 SCORE 和 AGE 中调整。

| 入口 | 候选范围 | 排序 |
| --- | --- | --- |
| 最新 | 当前筛选结果 | 置顶优先，再按时间和 ID 降序 |
| 热门 | 当前筛选结果 | 置顶优先，再按热度、时间和 ID |
| 精华 | 筛选结果中 FEATURED 为真的帖子 | 置顶优先，再按时间和 ID |
| 侧栏 24 小时热门 | 全站或当前分区最近 24 小时发布的帖子 | 按热度取前 5，置顶不参与，独立于关键词和附加标签 |
| 个人中心 | 当前用户对应的帖子 | 按帖子发布时间和 ID 排列 |

注意「24 小时热门」限定的是**发帖时间**。很早发布、今天突然走红的旧帖可以出现在热门排序中，不会进入该侧栏。

## 4. 点赞、收藏、关注为什么共用一张表

三种操作都要回答「这个用户是否对这篇帖子做过这件事」。[POST_ACTION](../src/main/resources/db/migration/V17__community_actions.sql) 用三列联合主键表示关系。

| POST_ID | USER_ID | KIND | 含义 |
| ---: | ---: | --- | --- |
| 42 | 72 | like | 72 给 42 点赞 |
| 42 | 72 | favorite | 72 收藏了 42 |
| 42 | 73 | follow | 73 关注了 42 |

同一人可以同时点赞和收藏。每种关系最多一行。USER_ID 是本地用户主键，不能直接填 GitHub ID。

### 跟踪一次重复关注

1. [卡片](../src/main/resources/templates/post-card.html) 提交 `POST /posts/42/actions/follow`，参数 active=true 明确表示希望进入关注状态。
2. [InteractionController](../src/main/java/com/_596/community/controller/InteractionController.java) 从拦截器提供的 Viewer 取得当前用户。浏览器不能指定另一个操作者。
3. [InteractionService.change](../src/main/java/com/_596/community/service/InteractionService.java) 验证操作种类，并锁定有效帖子。选择用 MERGE，取消用 DELETE。重复发送 true 仍只有一条关系。
4. [InteractionMapper.syncFollowers](../src/main/java/com/_596/community/mapper/InteractionMapper.java) 按关系重算原有 FOLLOW_COUNT。点赞和收藏数由列表 SQL 现场计算。帖子点赞通知作者，取消会撤回，给自己点赞不通知。
5. 提交后重定向回帖子操作栏，刷新不会再次提交表单。

### 关注者同时也是收件人怎么办

用户 B 关注了 A 的帖子。C 回复 B 的评论时，B 既是被回复者，又是关注者。

[PostCommentService.add](../src/main/java/com/_596/community/service/PostCommentService.java) 先保存评论、更新总数，再写直接回复通知。随后 [NotificationMapper.followers](../src/main/java/com/_596/community/mapper/NotificationMapper.java) 批量通知关注者，排除评论作者和这条评论已经通知过的用户。B 最终只收到一条「回复」。取消关注后，过去的消息保留，后续评论不再触发关注提醒。

## 5. 个人中心为什么显示不同的数据

| 路由 | 条件 |
| --- | --- |
| /profile/questions | 帖子作者是我 |
| /profile/replies | 发给我的回复、点赞、关注动态和组队消息 |
| /profile/comments | 我发表的有效评论和回复，包括在别人帖子下写的 |
| /profile/favorites | 存在当前用户的 favorite 关系 |
| /profile/following | 存在当前用户的 follow 关系，另附分区入口 |
| /profile/drafts | 当前用户的未发布草稿 |
| /profile/details | 社区名称、头像、简介与资料编辑 |

[ProfileController](../src/main/java/com/_596/community/controller/ProfileController.java) 根据 action 选择查询。我的消息由 NotificationController 处理。帖子、草稿和消息每页 10 条，我的评论每页 20 条。切换栏目不会继承其他栏目页码。点击评论标题沿用两级分页定位。

**自查**　用 A 发布、B 收藏、C 回复，分别打开三个账号的个人中心。若 B 的收藏出现在 A 的页面，优先检查过滤的是帖子作者还是 POST_ACTION.USER_ID。若总页数不正确，检查 countPosts 和 findRecent 是否拿到同一个过滤对象。

[下一篇　草稿、配图与组队](12-publishing-teams.md)
