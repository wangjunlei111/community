# 5. 首页、标签、分页和个人中心

[学习目录](README.md) · 上一章 [从发帖表单到作者编辑和图片读取](04-publish.md)

先打开浏览器里的 `/?tag=联机&page=2`，在 IndexController.index 打断点。观察 tag、page、result，再打开 index.html，逐个找出这些属性的用途。一次请求就能把 MVC 的三个部分串起来。

## 1. 首页为什么只需要一个列表查询和几个统计

IndexController 给 tag 默认值空字符串，page 默认 1。QuestionService.search 拆分标签并去掉两侧空白，供页面显示的 activeTag 仍是字符串，SQL 接收拆分后的标签列表，空列表不添加标签条件。MyBatis 根据参数决定进入哪些 if 分支。

| 调用 | 使用场景 | 数据库工作 |
| --- | --- | --- |
| countPosts | 所有列表 | 关联帖子和作者，与列表使用相同筛选条件 |
| findRecent | 总数大于零 | 一次 JOIN 取作者名、头像、正文、计数、编辑标记等，按时间和 ID 降序分页 |
| findPopularTags | 首页 | 排除空标签，分组计数，数量降序、同数按标签升序，最多六个 |

`POST_QUERY` 被列表和详情共用，`POST_FILTER` 被总数和列表共用。若只给列表加过滤条件，页码仍按全站帖子数计算，用户就可能点到空页。JOIN 取作者也避免了先取 10 帖再逐条查询 10 位作者的 N+1 问题。

首页按 POST_TAG 中的关联做组合筛选。例如「动作,攻略」要求同时具备两个标签。点击已选的热门标签可移除这一条件。详见[标签与推荐](10-community.md)。导航栏支持标题与正文关键词查询，分区与热度排序可以叠加，详见[第十一章](11-discovery.md)。

## 2. 亲手计算 PageWindow

假设筛选后有 73 帖，每页 10 条，请求第 5 页。先算有效页，再算偏移和导航窗口。

~~~text
totalPages  = ceil(73 / 10) = 8
currentPage = max(1, min(5, 8)) = 5
offset      = (5 - 1) × 10 = 40
first       = max(1, min(5 - 2, 8 - 5 + 1)) = 3
last        = min(8, 3 + 5 - 1) = 7
numbers     = [3, 4, 5, 6, 7]
~~~

SQL 跳过前 40 条，最多取 10 条。以最新排序中相同置顶状态的帖子为例，排序为 `GMT_CREATE DESC, ID DESC`。同一毫秒发布时，ID 是第二排序依据。这样固定数据集上页边界稳定。数据持续新增时 OFFSET 仍可能发生位移，评论定位会重新计算页码。

| 总数 | 请求页 | 实际页 | 偏移 | 数字链接 |
| ---: | ---: | ---: | ---: | --- |
| 0 | 1 | 1 | 0 | 空，总页数为 0 |
| 8 | 0 | 1 | 0 | 1 |
| 73 | 1 | 1 | 0 | 1 到 5 |
| 73 | 5 | 5 | 40 | 3 到 7 |
| 73 | 999 | 8 | 70 | 4 到 8 |

PageWindow.of 用 Math.ceilDiv 避免整数除法向下取整。总数为零时 Service 返回空列表，首页仍能展示热门标签。当前首页和我的帖子每页 10 篇，收到的评论每页 20 条，详情页每页 10 个讨论串，每串展开后独立显示 10 条回复。

## 3. 同一份分页 HTML 如何服务四个页面

`pagination.html` 的链接片段接收 prefix、label、totalPosts、currentPage、totalPages、pageNumbers、fragment 和 unit。假设点击 2，最终地址可以这样理解。

| 入口 | prefix 举例 | 后缀 | 结果 |
| --- | --- | --- | --- |
| 首页 | `/?tag=A%26B&page=` | 空 | `/?tag=A%26B&page=2` |
| 我的帖子 | `/profile/questions?page=` | 空 | `/profile/questions?page=2` |
| 收到的评论 | `/profile/replies?page=` | 空 | `/profile/replies?page=2` |
| 帖子讨论 | `/posts/42?commentPage=` | `#comments` | `/posts/42?commentPage=2#comments` |

首页让 Thymeleaf 的 URL 表达式先编码标签值。A&B 中间的 & 属于值，编码成 %26；两个参数之间的 & 才是分隔符，在 HTML 源码中会看到 &amp;。直接拼接原始标签会导致它被错误拆分。

只有页码窗口没包含 1 时才出现 «，没包含最后一页才出现 »。当前页用 span 标记 aria-current，边界处上一页或下一页不可点。首页总页数不超过一页时隐藏整个组件，个人中心和讨论列表有一页时仍可显示页码 1。

## 4. 用片段组织导航、卡片和布局

~~~html
<th:block th:replace="~{navigation :: assets}"></th:block>
<th:block th:replace="~{navigation :: navbar}"></th:block>
<th:block th:each="question : ${questions}">
    <article th:replace="~{post-card :: card(${question})}"></article>
</th:block>
~~~

`th:replace` 会替换当前宿主，`th:block` 允许组织循环而不增加多余标签。navigation 的 assets 先加载 jQuery 再加载 Bootstrap，defer 让脚本在解析后执行。登录和发布入口由 session.user 控制。

post-card 只关心一张卡片。头像缺失时显示占位，作者可能为空时显示社区用户。纯文本超过 260 字符时用 details 和 summary 收起。Markdown 在列表只展示摘要。

配图使用 lazy。canEdit 决定是否给作者展示编辑入口。关注关系写入 POST_ACTION，事务内重算 FOLLOW_COUNT。

读 index-feed.css 时先看页面骨架。`width: min(95%, 1600px)` 在宽屏限制行宽，主列 `minmax(0, 1fr)` 允许缩小，侧栏 `minmax(270px, 24%)` 保持可读性。

780px 及以下切换单列。横幅使用 clamp 限制高度，避免屏幕变宽后图片占满首屏。检查布局时至少试一次手机宽度、普通笔记本和超宽屏。

## 5. 个人中心的 action 值从哪来

访问 `/profile` 会重定向到 `/profile/questions`。路径中的 questions 由 `@PathVariable String action` 接收。

ProfileController 根据 switch 选择要查的数据，最终都返回 `profile`。

- questions 调 listOwnPosts，使用列表已有 totalPosts 作为帖子徽章，仅补查收到的评论总数。
- replies 调 listReceived，使用列表已有 total 作为评论徽章，仅补查帖子总数。
- details 从会话展示名称、登录名、简介，允许修改本地名称和简介。
- comments 展示本人写下的评论和回复。favorites、following 分别查询收藏与关注。drafts 显示私有草稿。
- 未知 action 导致 404。账号 ID 始终来自会话，不能通过 URL 指定他人账号读取个人页面。

**「回复我的评论」的准确含义** 当前 RECEIVED_FILTER 统计别人写在我创建的帖子下的评论，排除我自己以及已删除的发言。B 在我的帖子 42 下回复 C，也会出现在我的列表。B 在他自己帖子下回复我的发言，当前不会出现。个人中心徽章统计总量。导航铃铛单独显示[消息中心](10-community.md)的未读数量。点击帖子标题会带上目标评论 ID，详情页重新计算两级页码并展开目标串。

**练习** 用示例账号发布 11 篇带同一标签的帖子，观察首页和个人中心第二页都只剩 1 篇。再让另一位用户发一篇同标签帖子。首页增加一篇，个人中心总数不变。若不符合预期，先比较 countPosts 与 findRecent 绑定的 accountId。

## 源码索引

- [IndexController.java](../src/main/java/com/_596/community/controller/IndexController.java)
- [ProfileController.java](../src/main/java/com/_596/community/controller/ProfileController.java)
- [PageWindow.java](../src/main/java/com/_596/community/dto/PageWindow.java)
- [QuestionService.java](../src/main/java/com/_596/community/service/QuestionService.java)
- [QuestionMapper.java](../src/main/java/com/_596/community/mapper/QuestionMapper.java)
- [index.html](../src/main/resources/templates/index.html)
- [profile.html](../src/main/resources/templates/profile.html)
- [pagination.html](../src/main/resources/templates/pagination.html)
- [index-feed.css](../src/main/resources/static/css/index-feed.css)
- [profile.css](../src/main/resources/static/css/profile.css)

---

[返回目录](README.md) · 下一章 [一条回复怎样保存、分页、定位和高亮](06-comments.md)
