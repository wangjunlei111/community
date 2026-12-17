# 4. 从发帖表单到作者编辑和图片读取

[学习目录](README.md) · 上一章 [GitHub 登录、会话和访问权限](03-login.md)

用一篇标题为「周末联机招募」、标签为「联机」的帖子贯穿本章。先不传图片，确认数据库有一行；再加入图片，最后实现编辑。这样能把表单、文件上传和权限错误分开定位。

## 1. GET 只准备表单

浏览器访问 `GET /publish`，登录拦截通过后进入 PublishController.publish。`FormToken.PUBLISH.getOrCreate(session)` 从会话读取或生成令牌。

`model.addAttribute("submissionId", UUID.randomUUID())` 为这份新表单生成独立编号。最后返回 `publish`。

~~~html
<form method="post" enctype="multipart/form-data" th:action="@{/publish}">
    <input type="hidden" name="token" th:value="${session.publishToken}">
    <input type="hidden" name="submissionId" th:value="${submissionId}">
    <input name="title" required maxlength="100">
    <textarea name="description" maxlength="10000" required></textarea>
    <input name="tag" maxlength="100">
    <input type="file" name="image" accept="image/jpeg,image/png">
    <button type="submit">发布帖子</button>
</form>
~~~

这是最小教学表单，完整模板还根据 editingPost 切换地址和按钮。`name` 决定提交参数名，`id` 用于页面定位和 label 关联，`th:value` 在渲染时给 input 赋值，textarea 的初始内容放在标签内部。

浏览器构造 multipart 请求，Spring 将图片绑定为 MultipartFile。

**思考** 两个标签页同时打开发布页。它们共享 PUBLISH 会话令牌，各自获得不同的 submissionId，因此允许发布两篇内容相同的帖子。若同一表单因为连点发出两次，编号相同，数据库只接受一次。

## 2. POST 的处理顺序就是业务规则

| 顺序 | 入口 | 失败时发生什么 |
| --- | --- | --- |
| 1 | 校验登录、submissionId、token | 登录失效跳转授权，发布令牌无效重新打开表单 |
| 2 | PostFields.from 读取格式开关 | 标题、标签和纯文本去掉首尾空白，Markdown 保留缩进 |
| 3 | prepareForm 先 fillForm，再校验 | 标题或正文为空、标题或标签超过 100、正文超过 10000 都返回原页 |
| 4 | PostImageService.readImage | 拒绝损坏、超大或格式不符的图片 |
| 5 | QuestionService.publishBundle → QuestionMapper.insert | 找不到账号则显示错误，唯一键冲突按重复发布处理 |
| 6 | addFlashAttribute 后 redirect:/publish | 浏览器最终停留在 GET 表单，刷新不会自动重发上一次 POST |

### 为什么校验失败可以回填

~~~java
model.addAttribute("title", fields.title());
model.addAttribute("description", fields.description());
model.addAttribute("tag", fields.tag());
~~~

这些值通过同一次请求传回模板。比如标题全是空格、正文已写了三段，控制器返回 `"publish"`，模板仍能读取 model 中的正文。

成功后则重定向，普通 Model 不会自动跨越新请求，提示语通过 Flash 传递。原表单编号在校验失败后继续使用。浏览器文件选择框通常需要用户重新选择文件。

## 3. 落库时如何避免冒充和重复

简化后的写入语句如下，实际还写入标签、时间和配图。

~~~sql
INSERT INTO QUESTION (TITLE, DESCRIPTION, CREATOR, GMT_CREATE, SUBMISSION_ID)
SELECT #{title}, #{description}, ID, #{createdAt}, #{submissionId}
FROM "user" WHERE ACCOUNT_ID = #{accountId}
ORDER BY ID FETCH FIRST 1 ROW ONLY
~~~

accountId 从 Session 中的 GithubUser 获取。SELECT 无匹配行时插入行数为零。正常情况下通过 FINAL TABLE 取回新帖 ID，同一事务写入 POST_TAG。详见[第十章](10-community.md)。V4 的唯一约束是 `(CREATOR, SUBMISSION_ID)`。

并发时两次查询都可能判断「还没有」，唯一约束让数据库在写入时裁决竞争。当前控制器捕获 DuplicateKeyException 并给出友好提示。如果以后增加其他唯一键，要区分冲突来源。

## 4. 图片为什么独立成一个 Service

图片逻辑涉及输入流、解码器和资源释放，还需要同时服务发布和编辑。把它独立后，控制器只需要区分无图、有效图和失败。

1. 无文件或空文件返回 null。业务层最大 5 MB，即 5 × 1024 × 1024 字节。multipart 配置单文件 6 MB、整次请求 47 MB。超过传输层限制可能在进入方法前就失败。
2. ImageIO 从内容识别 reader，仅接受 JPEG 或 PNG。浏览器的 accept 和文件扩展名仅用于引导选择。
3. 读取宽高，任一维超过 4096 即拒绝，再尝试解码首张图。小文件也可能解码成大图，所以字节数和尺寸都要限制。
4. 返回 PostImage，包含确认后的 MIME 类型和原始字节。流由 try-with-resources 关闭，reader 在 finally 中 dispose。
5. 首图的类型与存储键写入 QUESTION 的 IMAGE_TYPE、IMAGE_KEY，另外最多 8 张的元数据存入 POST_IMAGE。旧图片仍能从数据库读取，详见[存储与迁移](14-media-search-logs.md)。帖子列表只取首图标志和附图数量。浏览器遇到 img 再按需请求 `GET /posts/{id}/image`，响应设置正确的 Content-Type 和 nosniff。图片不存在返回 404。

## 5. 编辑时怎样决定保留、替换还是删除

`GET /posts/42/edit` 先调用 requireOwnedPost。目标不存在返回 404，非作者返回 403。作者得到已回填的 publish.html。提交时再次检查所有权以及 PUBLISH 令牌。SQL 的 WHERE 条件包含 ID 和当前用户所属账号，未更新到一行时按无权处理。

| 选择新文件 | 勾选删除 | changeImage | 结果 |
| --- | --- | --- | --- |
| 否 | 否 | false | 动态 SQL 省略图片列，旧图保持原样 |
| 是 | 否 | true | 覆盖类型和字节 |
| 否 | 是 | true | 两列一起写为 NULL |
| 是 | 是 | 不执行 | 表单提示只能二选一 |

现在编辑配图按整组操作，见[草稿、多图和组队](12-publishing-teams.md)。这个表解释了为什么一个 `replacement == null` 无法区分「保留」和「删除」。成功后写入 EDITED_AT，返回帖子详情页，保留原作者、创建时间和已有互动统计。

## 6. 自己验收

发布一篇带 PNG 的帖子，记住 ID。只改标题后点击图片，确认仍然可读。再选择删除，确认卡片没有破图。用第二个账号访问原编辑地址，应看到 403。数据库只读取元数据即可检查图片状态。

~~~sql
SELECT ID, TITLE, CREATOR, EDITED_AT, IMAGE_TYPE,
       IMAGE_KEY, OCTET_LENGTH(IMAGE_CONTENT) AS LEGACY_BYTES
FROM QUESTION ORDER BY ID DESC FETCH FIRST 5 ROWS ONLY;
~~~

对应自动测试 `publishAndEditPreserveOwnershipAndImage` 覆盖图片解码、错误输入、非作者更新、保留与删除。它直接调用 Service，上传表单的浏览器行为仍需单独验证。

## 源码索引

- [PublishController.java](../src/main/java/com/_596/community/controller/PublishController.java)
- [FormToken.java](../src/main/java/com/_596/community/controller/FormToken.java)
- [QuestionService.java](../src/main/java/com/_596/community/service/QuestionService.java)
- [PostImageService.java](../src/main/java/com/_596/community/service/PostImageService.java)
- [PostImage.java](../src/main/java/com/_596/community/dto/PostImage.java)
- [publish.html](../src/main/resources/templates/publish.html)
- [post-card.html](../src/main/resources/templates/post-card.html)

---

[返回目录](README.md) · 下一章 [首页、标签、分页和个人中心](05-pages.md)
