# 6. 一条回复怎样保存、分页、定位和高亮

[学习目录](README.md) · 上一章 [首页、标签、分页和个人中心](05-pages.md)

**对照源码**　[PostController.java](../src/main/java/com/_596/community/controller/PostController.java) · [CommentController.java](../src/main/java/com/_596/community/controller/CommentController.java) · [PostCommentService.java](../src/main/java/com/_596/community/service/PostCommentService.java) · [PostCommentMapper.java](../src/main/java/com/_596/community/mapper/PostCommentMapper.java) · [PostComment.java](../src/main/java/com/_596/community/dto/PostComment.java) · [post.html](../src/main/resources/templates/post.html) · [post-comment.html](../src/main/resources/templates/post-comment.html) · [comment.js](../src/main/resources/static/js/comment.js)

假设登录的是 panda596，GitHub ID 为 596，本地 ID 为 7。帖子 42 下已有另一位作者写的评论 100。我们要回复「周六八点可以吗？」。本章从页面点击走到数据库，再返回浏览器。

## 1. 先区分页面上的三个动作

|动作|浏览器干了什么|服务器是否收到请求|
|---|---|---|
|点击回复|读取 data-id 和作者文字，修改隐藏字段、标题、按钮，聚焦输入框|脚本正常时没有请求|
|点击取消回复|清空正文、replyTo，恢复写评论，隐藏取消按钮，整理地址|没有写请求|
|发送回复|序列化表单，POST 返回最新讨论列表，替换对应 DOM|正常成功路径一次 POST|

post-comment.html 给回复链接同时提供 `data-id` 和带 replyTo 的 href。comment.js 给固定父节点 #comments 绑定委托监听，按 .comment-reply 匹配点击目标。因为局部更新会替换整个 #comment-list，直接绑定在旧子节点上的事件会随旧 DOM 消失。固定父节点仍在，新回复同样能继续被回复。

~~~javascript
const name = $(this).closest('.comment-item').find('.feed-author strong').text();
setReply(this.dataset.id, name);
body.trigger('focus');
~~~

在例子中写入 replyTo 的值是 100，显示文字来自目标作者。提交不依赖这个名字，服务端根据评论 ID 查询真实关系。取消会执行 `body.val('')`。发送失败保留正文。若业务码为 3001，目标已经失效，页面会清除回复对象并提示重新选择。其余处理见[统一错误码](07-views-errors.md)。这两条路径不能共用一个无条件清空函数。

## 2. 现在成功路径只发一次请求

~~~text
POST /posts/42/comments?ajax=fragment
Content-Type: application/x-www-form-urlencoded
X-Requested-With: XMLHttpRequest

token=会话令牌
submissionId=当前表单的UUID
commentPage=当前页
replyTo=100
body=周六八点可以吗？
~~~

上面按字段展开，浏览器实际会进行 URL 编码。`form.serialize()` 收集带 name 的表单控件，disabled 字段通常不会被序列化，所以发送时正文用 readOnly 锁定，按钮用 disabled，另有 sending 防止重复触发。15 秒超时只说明浏览器没有及时收到响应，数据库仍有可能已经提交。

~~~mermaid
sequenceDiagram
    participant B as comment.js
    participant C as CommentController
    participant S as PostCommentService
    participant D as H2
    B->>C: POST ajax=fragment
    C->>C: 检查登录、token、正文
    C->>S: add(42,596,正文,100,UUID)
    S->>D: INSERT SELECT 并取回新主键
    S->>D: COMMENT_COUNT 加一
    D-->>S: 事务完成
    S-->>C: 新评论 ID 103
    C->>S: 计算 103 所在页并读取讨论串
    C-->>B: post :: commentList
    B->>B: 替换列表、更新计数、定位 #comment-103
~~~

CommentController.submitFragment 与 JSON 接口共用 submit。校验会话令牌后对 body 做 strip，长度为 1 到 2000。成功后将 focus 和下一次 submissionId 放进 Model。renderList 计算实际所在页，读取评论计数和讨论串，只渲染 post.html 的 commentList 片段。帖子正文、导航、输入框不会被替换。这个操作不会额外触发帖子详情的阅读计数。

### 为什么代码里还有其他入口

|接口|返回值和用途|
|---|---|
|`POST /posts/{id}/comments?ajax=fragment`|当前页面使用，要求提交编号，成功返回一段 HTML|
|`POST /posts/{id}/comments?ajax=true`|兼容 JSON 客户端，成功时 code 为 0，ResultDTO.data 为评论 ID 字符串|
|`POST /posts/{id}/comments`|无 ajax 参数时的普通表单提交，成功重定向，失败用 Flash 回填|
|`GET /posts/{id}/comments/list?focus=103`|按已有评论重新读取 HTML 片段，仍可独立使用|
|`GET /posts/{id}/comments/103`|从个人中心等位置重新定位页码并重定向|

早期实现先 POST 获取 JSON 再 GET 获取片段。现在只在需要时独立读取片段。一次 HTTP 请求仍包含多次 SQL，不能把两个计数混为一谈。

## 3. SQL 如何保证回复关系有效

在 PostCommentMapper.insert 找到 `SELECT ID FROM FINAL TABLE (...)`。内部 INSERT … SELECT 同时选择三类记录。

1. 用 URL 的 postId 找 QUESTION。
2. 用会话的 GitHub ID 匹配本地用户，写入 AUTHOR_ID。
3. LEFT JOIN 目标评论，连接条件同时要求目标 ID 和 POST_ID 相符。replyTo 为空时允许写顶层评论，非空时必须找到匹配目标。

如果 100 属于帖子 43，向帖子 42 提交 replyTo=100 不会选出待插入行。服务层发现返回 ID 为空，抛出 404。单独的外键只能验证目标存在，不能自动验证同帖归属。H2 的 FINAL TABLE 直接取得本次插入的 ID，避免用 MAX(ID) 误认另一个用户刚刚写入的行。

## 4. 为什么并发提交只增加一次

`PostCommentService.add` 使用 @Transactional 将新增评论和更新帖子计数放在同一事务内。第二步抛出未被处理的运行时异常时，第一步也应回滚。事务保持两项变更一致，唯一约束负责处理同一表单被多次执行。

~~~sql
ALTER TABLE POST_COMMENT ADD CONSTRAINT UQ_COMMENT_SUBMISSION
    UNIQUE (AUTHOR_ID, SUBMISSION_ID);
~~~

假设四个并发请求带同一用户、同一 UUID、同帖、同目标和同正文。第一条成功插入 ID 103 并增加计数。其他请求遇到 DuplicateKeyException 后，findSubmission 检查账号、帖子、UUID、正文和父评论。匹配就返回 103，提前结束，不再加一。相同 UUID 换不同正文则返回 409。SQL 用 IS NOT DISTINCT FROM 比较可空 replyTo，让两个 NULL 能视为相同目标。

旧接口允许不传 submissionId，空值没有同等去重保证。不同 UUID 代表不同操作，即使两条正文相同也允许发布。幂等解决的是「同一次动作被重放」，不等于内容查重。

## 5. 如何让所有楼中楼跟着同一个根评论翻页

|ID|回复目标|正文示意|归属|
|---:|---:|---|---|
|100|NULL|周末有人吗|根 100|
|101|100|我可以|根 100|
|102|NULL|还有空位吗|根 102|
|103|100|周六八点可以吗|根 100|
|104|103|八点见|根 100|

一共 5 条评论，只有 2 个讨论串。评论总数 COMMENT_COUNT 为 5，讨论分页 total 为 2。把所有行直接 LIMIT 10 可能把 104 和 100 分开。当前做法分成 SQL 和 Java 两步。

**SQL 先确定根，再取后代。** countRoots 只数 REPLY_TO_ID IS NULL。findThreadPage 的 WITH RECURSIVE 先按 ID 倒序分页取根，再反复查找指向上一批评论的子节点。最终结果按 ID 正序交给 Java。

**Java 用 Map 找归属。** 遇到根 100 创建 CommentThread，存入 Map[100]。遇到 101，从 Map[100] 取到讨论串，追加后令 Map[101] 也指向同一对象。103 同理。遇到 104 时只需看 Map[103] 就能找到根 100。处理完将根列表反转，最新根 102 排在前面。此处依赖正常写入时父评论先于子评论取得 ID，导入历史数据时要注意这个前提。

页面只缩进一个回复层，用「回复 @某人」表达实际父子关系。每页限制的是根数量，热门讨论串仍可能包含很多回复。数据量大时应测量片段大小，再决定是否增加按串展开。

## 6. 定位、高亮和新编号

从个人中心打开 104 时，递归 ancestors 沿 `104 → 103 → 100` 找根。假设有 23 个根比 100 新，每页 10 串，页码是 `23 / 10 + 1 = 3`，这里使用整数除法。定位接口最终把浏览器带到 `/posts/42?commentPage=3#comment-104`。锚点由浏览器处理，CSS 的 .comment-item:target 提供高亮。

AJAX 成功时 JS 从 data-focus 找新评论，从 data-page 和 data-count 更新页码与帖子计数，从 data-next 取下一次 UUID。使用 history.replaceState 修改当前地址，scrollIntoView 将目标移到视口中央。滚动和高亮分别由 JS 与 CSS 负责。

**调试清单** 打开 F12 → Network，筛选 Fetch/XHR。点回复时不应出现写请求；提交成功应看到一条 fragment 请求，Response 内含 comment-list 和新增 ID。再点新增评论下的回复，输入草稿后取消，确认输入框为空。若遇到 401 先检查会话；403 检查表单令牌；404 检查帖子与目标是否匹配；409 检查是否复用了已经提交的编号。

---

[返回目录](README.md) · 下一章 [阅读量、事务、定时清理和异常处理](07-views-errors.md)
