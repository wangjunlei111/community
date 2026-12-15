# 8. 怎样把能跑的代码写得更清楚

[学习目录](README.md) · 上一章 [阅读量、事务、定时清理和异常处理](07-views-errors.md)

拿到能运行的功能后，先写下可观察的行为，再决定怎么改结构。比如「只改标题仍保留原图」「同一编号重试只新增一次」「点击取消清空草稿，发送失败保留草稿」。这些句子既能指导拆方法，也能直接用于命名测试。

## 1. 根据变化原因划分职责

| 需求变化 | 优先打开 | 理由 |
| --- | --- | --- |
| 上传新增一种图片格式 | PostImageService、publish.html | 检测格式与浏览器选择提示要同步 |
| 作者才能修改 | QuestionService、QuestionMapper | 业务判断和数据库写入范围 |
| 回复按钮位置变化 | post.html、index-feed.css | 保持提交字段和路由不变 |
| 评论每页改为 15 串 | PostCommentService | 一级分页与定位共享 THREAD_PAGE_SIZE，串内分页独立使用 REPLY_PAGE_SIZE |
| 时间窗口改为 1 小时 | PostViewService | 时间比较与调度共用配置 |
| GitHub 用户 JSON 变化 | GithubProvider、GithubUser | 外部协议和字段映射 |
| 想改错误提示 | PageException 抛出点或 GlobalExceptionHandler | 前者知道业务原因，后者负责通用错误 |

看到很长的 Controller 时先把语句按职责标记。与 HttpSession、Model、RedirectAttributes 直接相关的通常留在 Web 层。

需要一起成功的写操作放在 Service。判断格式、读取图像和关闭流可以单独测试，适合抽成 PostImageService。不要为了每个三行方法再建一层接口。

## 2. 从一段难维护的代码做重构

以下是教学反例，展示为什么简单功能也容易变复杂。

~~~java
if (image != null && !image.isEmpty()) {
    // 识别格式，检查宽高，解码并读取字节
    // 在发布和编辑两个入口各复制一遍
}
mapper.update(...);
~~~

先固定四种图片决策，再抽出共用解析，最后让 SQL 决定是否包含图片列。改完后调用方可以读成两个动作。

~~~java
PostImage replacement = images.readImage(image);
questions.update(id, user.getId(), fields, removeImage, replacement);
~~~

实际控制器还会把读取异常转成表单提示。这里的可读性来自参数语义。removeImage 表达用户意图，replacement 表达新数据。不要仅凭 replacement 为空就覆盖数据库里的旧字节。把这种不容易从类型读出的规则写在条件旁。

## 3. 用类型消除含糊的参数

- `QuestionService.PostFields` 将标题、正文、标签归在一起，from 负责统一 strip。传三个连续 String 时，编译器无法判断调用者是否交换了正文和标签。
- `QuestionFeedItem` 表示卡片查询结果，`PostImage` 专门返回类型和字节。把 BLOB 放进每个列表对象会增加无用读取。
- `PostComment` 的 replyToId 使用 Long 允许 null 表示根。若用 0 代替，需要每层都记得这个特殊数字。
- `PageWindow` 保存不可随意改写的分页元数据。record 自动生成访问器和按组件比较的 equals 等方法，里面若持有可变 List 或 byte[]，元素仍可能改变。
- `ResultDTO<T>` 把成功标志、稳定业务编号、消息与数据组织起来。JSON 评论接口把数据库长整数 ID 转为字符串，可以避免浏览器数字精度问题。
- `GithubUser` 是外部数据和会话里的对象，`generated.model.User` 是持久化对象。两者都有 ID，语义不同。不要让表单直接绑定带身份字段的数据库实体。

## 4. Lombok 和构造器注入解决了什么

~~~java
@Service
@RequiredArgsConstructor
public class PostImageService {
    private final QuestionMapper questionMapper;
}
~~~

编译阶段 Lombok 根据未初始化的 final 字段生成构造器。Spring 找到唯一构造器并传入 Mapper 代理。手写等价构造器如下，实际类中二选一。

~~~java
public PostImageService(QuestionMapper questionMapper) {
    this.questionMapper = questionMapper;
}
~~~

这样依赖集中体现在对象构造阶段，单元测试可以自行传入替身。`@Getter` 和 `@Setter` 用于需要属性赋值的 DTO，`@Slf4j` 提供日志字段。

避免对带密钥的对象盲目生成并打印所有字段。若 Maven 能编译、IDE 显示找不到 getter，先重新导入 Maven 并检查注解处理器和 JDK 一致性。

## 5. 共享代码之前，先找出必须一致的规则

| 可复用部分 | 仍然需要区分的部分 |
| --- | --- |
| FormToken.getOrCreate 和 matches | 发布与评论使用两个会话键，OAuth state 还要消费一次 |
| PageWindow 的页码算法 | 帖子、评论串、收到的评论有各自页大小 |
| pagination.html 的箭头和数字 | 首页要编码标签，详情页要带锚点 |
| QuestionMapper.POST_FILTER | 列表查询需要作者资料，纯统计可省去 JOIN |
| CommentController.submit | HTML 片段、JSON 和普通跳转的响应契约不同 |

简单判断技巧是想象其中一个功能独立改变。若另一处也必须修改，说明共享一条规则很合适。若只是今天写法恰好相同，过早抽取会产生一串布尔开关。

## 6. 提升性能时怎样拿证据

从浏览器 Network 看请求次数、响应大小，再从数据库看执行计划。当前正常评论路径省掉一次串行 HTTP 往返，同时仍会计算所在页和读取该页的一级评论。

定位到具体回复时额外读取对应串的一页。卡片省去图片 BLOB，代价是浏览器可能再发配图请求。索引让读取更有机会减少扫描，也要付出额外空间与维护成本。

在一份有代表性的测试库运行以下只读查询。分别挑选高频标签和少见标签，比较扫描计数、排序和索引名称。

~~~sql
EXPLAIN ANALYZE
SELECT ID, TITLE FROM QUESTION
WHERE TAG = '联机'
ORDER BY GMT_CREATE DESC, ID DESC
OFFSET 0 ROWS FETCH NEXT 10 ROWS ONLY;
~~~

V12 中 IDX_QUESTION_RECENT 对应无过滤时的排序，IDX_QUESTION_TAG_RECENT 将等值筛选列放在排序列之前，IDX_USER_ACCOUNT 支持用 GitHub ID 查账号。

索引名出现不代表整页一定更快。完整 SQL 还包括 JOIN，深分页要跳过前面的记录，热门标签统计也有自己的代价。对比时保持数据、参数和运行环境一致。

## 7. 在当前版本上继续练习

以下为改进练习，不代表已实现。

1. **减少隐含约定。** 当前用户 GMT_CREATE 用毫秒，GMT_MODIFIED 为整数秒。先写测试确认读写单位，再设计迁移。仅改 Java 乘除法会让历史时间错位。
2. **区分索引和唯一约束。** ACCOUNT_ID 有普通索引。登录保存的 synchronized 只覆盖同一实例。若要保证多实例下账号唯一，先检查历史重复行和外键引用，设计合并方案，再考虑唯一约束。
3. **把 HTTP 层和业务层之间的边界写清。** 当前部分 Service 抛出的 PageException 通过 ErrorCode 关联 HTTP 状态。若将来增加独立客户端或批处理，可让业务异常只携带原因，再由 Web 层映射状态。
4. **让难读的条件有名字。** 先写清「什么情况下可以修改」「什么情况下重复计数」，再取方法名。避免 handleData、doSomething 一类无法说明结果的名字。
5. **按风险写注释。** `// 评论数量加一` 只是重复方法名；`// 重试返回已有 ID，不能再次增加评论数` 说明了下一个维护者可能破坏的约束。

**自检** 在一次提交中只改变一个主要行为。先运行旧测试，改动后检查失败路径、并发和权限，再看 diff 是否包含无关格式、生成代码、数据库或凭据。能解释为什么保留某段重复，往往比把所有重复强行合并更重要。

## 源码索引

- [PublishController.java](../src/main/java/com/_596/community/controller/PublishController.java)
- [QuestionService.java](../src/main/java/com/_596/community/service/QuestionService.java)
- [PostCommentService.java](../src/main/java/com/_596/community/service/PostCommentService.java)
- [PageWindow.java](../src/main/java/com/_596/community/dto/PageWindow.java)
- [V12__post_indexes_and_comment_submission.sql](../src/main/resources/db/migration/V12__post_indexes_and_comment_submission.sql)

---

[返回目录](README.md) · 下一章 [从断点到自动化测试、打包与交付](09-testing.md)
