# 06　评论与讨论串

[手册首页](README.md)　/　[上一章 · 首页与个人中心](05-pages.md)　/　[下一章 · 阅读和异常](07-views-errors.md)

> **先动手**　找一条有回复的一级评论，打开浏览器的 Network 面板。第一次点「展开」会出现一次 GET，收起后再展开同一页没有新请求。接着回复其中一位玩家，查看 POST 返回的 HTML 和地址栏变化。

## 从一场联机邀约开始

帖子 42 下面有四条发言。页面只缩进一层，数据库同时保存两个关系。

| ID | 内容 | 直接回复谁 · REPLY_TO_ID | 属于哪一串 · ROOT_ID |
| --- | --- | --- | --- |
| 100 | 周末组队吗？ | 空 | 空 |
| 101 | 周六可以。 | 100 | 100 |
| 102 | 我也参加！ | 100 | 100 |
| 103 | @101 八点见？ | 101 | 100 |

页面顶部显示 **4 条评论**，100 下面的按钮显示 **展开 3 条回复**。帖子总数包含一级评论和所有有效回复。串内数量只数该根下面尚未删除的回复，包括回复的回复。

第一层按 ID 从新到旧排列，第二层按 ID 从旧到新排列，双方独立分页，每页各 10 条。这样玩家能优先看到新话题，展开后又可以按时间顺序读对话。

### 先看数据库，再看页面

[V13 迁移](../src/main/resources/db/migration/V13__comment_threads_and_likes.sql) 增加 ROOT_ID、DELETED、串内查询索引和 COMMENT_LIKE。已有数据通过递归查询从每个根往下走，沿途带着根 ID，在临时表中记录归属，然后一次回填。

新评论写入时直接继承父节点归属。

~~~sql
COALESCE(target.ROOT_ID, target.ID)
~~~

- 一级评论没有 target，结果为空。
- 回复 100 时目标本身是根，取 100 的 ID。
- 回复 101 时已有 ROOT_ID，直接沿用 100。

**为什么还要保留 REPLY_TO_ID？** 只存 100 就无法知道 103 实际在和 101 对话。模板里「回复 @玩家」使用直接父节点；展开、分页、定位使用根节点。

## 一次展开会经过哪些代码

~~~mermaid
sequenceDiagram
    participant B as 浏览器
    participant C as CommentController
    participant S as PostCommentService
    participant M as PostCommentMapper
    B->>C: GET /posts/42/comments/100/replies?page=1
    C->>S: replies(42,100,1,当前账号)
    S->>M: findRoot 校验归属并取有效回复总数
    S->>M: findReplies 查询这一页
    S-->>C: ReplyPage
    C-->>B: post-comment :: replies
    B->>B: 填入对应楼层并展开
~~~

### 首次访问

PostController 调用 listForPost。countRoots 和 findRoots 共用 ROOT_FILTER，确保总页数和查询范围一致。普通首屏只渲染一级评论及汇总信息，不把全部回复正文塞进隐藏节点。

一级评论带头像、楼主标志、发布时间、点赞数和当前用户状态。楼主由本地用户 ID 与帖子 CREATOR 比较，显示名相同不会误判。头像为空时显示文字占位。时间元素保留完整时间，JS 每分钟更新「刚刚」「几分钟前」等相对时间。

### 展开、翻页与缓存

1. comment.js 将点击委托给固定容器 `#comments`。列表局部替换后，新按钮仍然有效。
2. 第一次展开请求对应根的回复片段。后端同时校验帖子、根 ID 和可见状态。拿另一个帖子的根 ID 请求会得到 404。
3. 收起仅隐藏面板，保留当前页 DOM。再次展开直接显示。点击页码时只替换这一串的内容。
4. 重新提交评论后列表会重新渲染，旧 DOM 缓存随之失效。其他玩家的新回复不会主动推送到已打开的页面。

## 发送回复与定位

假设登录的是 GitHub 用户 596，对 101 点击「回复」。脚本把作者名写到 label，把 ID 写入隐藏字段。然后浏览器发出一次表单 POST。

~~~text
POST /posts/42/comments?ajax=fragment
token        当前 Session 中的评论令牌
submissionId 本次提交的 UUID
replyTo      101
body         八点见？
~~~

浏览器实际以表单编码发送。发送期间按钮禁用，正文控件只读，防止重复提交同时保留序列化内容。主动取消会清空正文和目标；请求失败会保留草稿。目标失效时解除回复关系，避免把草稿自动发成一级评论。

### 写入过程

1. SessionInterceptor 检查登录，CommentController 校验 token，正文去掉首尾空白后要求 1 到 2000 个字符。
2. PostCommentService.add 在事务中锁定被回复的有效行。插入语句再次限定同一帖子。作者从会话账号查到本地 ID，浏览器没有指定作者的权力。
3. H2 的 FINAL TABLE 返回本次新增的 ID。新增评论与帖子 COMMENT_COUNT 加一处于同一个事务，异常回滚时不会只保留其中一步。
4. 唯一约束 `(AUTHOR_ID, SUBMISSION_ID)` 处理并发重试。同一个编号且帖子、内容、父评论相同，就返回已有 ID，避免二次加一。复用编号但内容不同得到 409。兼容入口省略编号时没有同等去重保证。

### 两层页码如何一次算对

换一个数据量更大的例子。目标回复 103 属于根 50，有 23 个比 50 新的可见根，同串中有 12 条排在目标之前的有效回复。用整数除法分别计算。

~~~text
一级评论页 = 23 / 10 + 1 = 3
串内回复页 = 12 / 10 + 1 = 2
~~~

个人中心的链接先到 `/posts/42/comments/103`，再重定向到 `/posts/42?focus=103#comment-103`。

服务端通过 focus 找到目标，一次渲染第 3 页以及根 50 的第 2 页。浏览器拿到 HTML 时目标已经存在，锚点负责滚动，CSS 的 :target 提供高亮。

提交回复也复用同一套页码计算。成功响应只返回最新列表片段，data-focus 指向新增行，data-next 提供下一次提交编号。页面替换列表、更新计数并滚到新增行。正常发送无需追加 GET。

## 点赞和删除

| 操作 | 服务器规则 | 为什么这样设计 |
| --- | --- | --- |
| 点赞 | POST 到评论下的 `/like`，提交 liked=true | 同一用户和评论只有一个联合主键，重复设置不叠加 |
| 取消点赞 | 同一接口提交 liked=false | 删除当前用户自己的点赞行，返回实际总数 |
| 删除 | POST 到 `/delete`，会话用户必须是评论作者 | 仅隐藏按钮无法阻止别人直接发请求 |
| 删除后仍有回复 | 清空正文，标记 DELETED，移除点赞并减一 | 保留对话关系，避免删除其他人的内容 |

以上写操作均需登录和评论表单令牌。点赞、回复和删除同一对象时先锁定目标行。删除后不能再给该条点赞或直接回复，但仍可回复其下有效的发言。删除一级评论后若仍有回复，显示占位；最后一个有效回复删除后，整串从可见列表消失。个人中心也过滤已删除评论。

## 接口速查

以下路径均以 `/posts/{id}/comments` 开头。

| 方法 | 后缀 | 成功响应 |
| --- | --- | --- |
| POST | `?ajax=fragment` | 评论列表 HTML，要求 UUID |
| POST | `?ajax=true` | 兼容 JSON，data 是评论 ID 字符串 |
| POST | 无参数 | 普通表单提交后重定向 |
| GET | `/list?focus=103` | 目标所在的列表片段 |
| GET | `/103` | 定位重定向 |
| GET | `/100/replies?page=2` | 只包含串内回复和分页 |
| POST | `/103/like` | JSON 中的最新点赞数 |
| POST | `/103/delete` | 删除后的列表片段 |

## 推荐断点

| 要观察什么 | 从这里开始 |
| --- | --- |
| 初次渲染与目标定位 | [PostController](../src/main/java/com/_596/community/controller/PostController.java) · [CommentController](../src/main/java/com/_596/community/controller/CommentController.java) |
| 事务、锁与分页 | [PostCommentService](../src/main/java/com/_596/community/service/PostCommentService.java) · [PostCommentMapper](../src/main/java/com/_596/community/mapper/PostCommentMapper.java) |
| 用户状态和时间 | [PostComment](../src/main/java/com/_596/community/dto/PostComment.java) |
| 按钮、片段、页面行为 | [post.html](../src/main/resources/templates/post.html) · [post-comment.html](../src/main/resources/templates/post-comment.html) · [comment.js](../src/main/resources/static/js/comment.js) · [comments.css](../src/main/resources/static/css/comments.css) |
| 跨页和权限测试 | [DiscussionTests](../src/test/java/com/_596/community/DiscussionTests.java) |

评论提交和点赞还会在同一事务中写入通知。收件人判断、撤回和已读跳转见[第十章](10-community.md)。

[返回目录](README.md)　·　[下一章 · 阅读量与异常处理 →](07-views-errors.md)
