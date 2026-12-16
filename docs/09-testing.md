# 9. 从断点到自动化测试、打包与交付

[学习目录](README.md) · 上一章 [怎样把能跑的代码写得更清楚](08-clean-code.md)

只看页面「好像正常」不容易发现数据重复、越权修改和分页错位。这里给出一套可以反复执行的验证流程。先在内存库运行自动测试，再在隔离环境检查浏览器行为。

## 1. 运行和阅读测试

~~~powershell
.\mvnw.cmd test
.\mvnw.cmd "-Dtest=CommentAjaxTests" test
.\mvnw.cmd "-Dtest=CommunityApplicationTests#countsOneViewPerSessionWithinWindow" test
~~~

各组测试使用独立的 H2 内存数据库。启动时让 Flyway 建立真实表结构。CommunityApplicationTests 使用事务回滚；CommentAjaxTests 通过随机端口启动服务器，构造测试 Session 和 HTTP 请求。后者在服务端线程执行，不能指望调用端的测试事务替它回滚。

| 测试方法 | 怎样构造问题 | 关键断言 |
| --- | --- | --- |
| filtersAndPaginationUseTheSameScope | 两名作者、12 篇帖子、不同标签和异常页码 | 筛选总数与结果一致，越界页夹到有效范围，个人列表不串号 |
| countsOneViewPerSessionWithinWindow | 一个会话访问两次，再换会话 | 阅读数依次为 1、1、2，数据库最终为 2 |
| publishAndEditPreserveOwnershipAndImage | 微型 PNG、无效图片、作者和其他用户 | 无效图片被拒，非作者无法更新，保留和删除图符合选择 |
| submitAndRefreshThread | 真实 HTTP 写入、无效令牌、目标不存在、同一表单四次并发 | 响应与计数正确，特殊字符转义，重试只新增一条，改内容复用编号得到 409 |
| missingPostHasSameBusinessCodeInHtmlAndJson | 同一不存在的帖子请求 HTML 和 JSON | 两者均返回 404 和业务码 2001 |
| paginationPreservesEncodedTag | 11 条标签为 A&B 的帖子 | 第二页链接仍携带完整标签 |

打开 `target/surefire-reports` 查看具体失败断言。BUILD SUCCESS 只能说明这些测试通过。真实 GitHub 授权、浏览器自动滚动、手机布局和跨天的会话有效期还需要额外验证。

### 迁移回归测试

[CommentMigrationTests.java](../src/test/java/com/_596/community/CommentMigrationTests.java) 先迁移到 V12，写入两条根评论和两层回复，执行到 V16 后再插入已读消息，最后升级到 V19。验证标签拆分、通知编号、已读状态及下一个自增编号。断言直接回复对象和帖子总数不变，旧回复已经挂到正确的根上。

### 讨论串专项测试

[DiscussionTests.java](../src/test/java/com/_596/community/DiscussionTests.java) 用模拟的 GithubProvider 完成 OAuth 交换，其余请求经过本地 HTTP 接口和实际数据库。测试不需要真实账号。新增用例覆盖标签组合与推荐、消息权限与幂等、Markdown 预览和格式切换。操作步骤见[第十章](10-community.md)。

[FeatureTests.java](../src/test/java/com/_596/community/FeatureTests.java) 覆盖搜索排序、用户关系、账号切换、草稿私有性、真实多图表单、组队并发审批、举报与封禁。可先运行 `.\mvnw.cmd "-Dtest=FeatureTests" test`。

~~~powershell
.\mvnw.cmd "-Dtest=DiscussionTests" test
~~~

- **两层分页**　先写一条根和 12 条连续回复，再加 10 条更新的根。首页不应返回旧串正文；定位最后一条回复时，根和回复都在第 2 页。
- **权限与计数**　重复点赞只计一次；非作者删除返回 403；根删除后有效回复仍可见；最后一条回复删除后占位消失。
- **登录状态**　验证弹窗 state 只能用一次。真实浏览器还需检查窗口拦截、账号切换、保留草稿和主动取消。

## 2. 第一次自己写回归测试

假设你刚修复「最后一页只有一条记录时，上一页按钮错误消失」。先把问题减到 11 条、每页 10 条。下面是可放入现有测试类的示例，未写进业务项目。

~~~java
@Test
void secondPageStartsAfterTenPosts() {
    var page = com._596.community.dto.PageWindow.of(11, 10, 2);
    assertEquals(2L, page.totalPages());
    assertEquals(2L, page.currentPage());
    assertEquals(10L, page.offset());
    assertEquals(java.util.List.of(1L, 2L), page.numbers());
}
~~~

这只能证明页码计算正确。接着增加 HTTP 测试，请求带 page=2 的页面，断言上一页链接指向 page=1。若第一条测试通过而第二条失败，就把注意力移到模板参数与条件判断。若响应 HTML 正确但点击无效，再查 CSS 遮挡和 JS 事件。

## 3. 四条手工验证路线

| 场景 | 步骤 | 应当观察到 |
| --- | --- | --- |
| 首次登录 | 无痕访问首页 → 登录 → 同意授权 → 返回 | 导航展示名称，数据库有用户，再登录不会改变原本帖子作者 |
| 发布与编辑 | 提交空标题 → 补写 → 加图发布 → 只改标题 → 删除图 | 文本回填，成功后重定向，图片先保持再移除 |
| 评论交互 | 点击回复 → 输入 → 取消 → 再回复 → 发送 | 取消清空，发送只出现一次片段 POST，评论数更新，新增行可以继续回复 |
| 定位与访问 | 另一位用户评论我的帖子 → 个人中心点击 → 刷新 | 定位到正确讨论页并高亮，同一会话在窗口内不重复计数 |

**检查评论数一致性** 在测试库运行下面的只读查询。LEFT JOIN 让零评论帖子也参与比较。COUNT(c.ID) 忽略空联接行，使用 COUNT(*) 会错误地把零评论算为一条。

~~~sql
SELECT q.ID, q.COMMENT_COUNT, COUNT(c.ID) AS ACTUAL_COUNT
FROM QUESTION q LEFT JOIN POST_COMMENT c ON c.POST_ID = q.ID AND NOT c.DELETED
GROUP BY q.ID, q.COMMENT_COUNT
HAVING q.COMMENT_COUNT <> COUNT(c.ID);
~~~

期望没有结果。若有差异，先查是否有人手工插入评论、其他写路径是否绕过 Service，以及重试是否再次加一。修复原因后再设计数据校正，避免用一次覆盖更新掩盖持续发生的问题。

## 4. 浏览器、Java 和 SQL 分别在哪看

1. F12 → Network。看请求方法、地址、状态码、Form Data、响应类型。打开 Preserve log 可以跟踪多次重定向。截图前隐藏 Cookie、token、code 和密钥。
2. IDEA 给 SessionInterceptor.preHandle、CommentController.submitFragment、PostCommentService.add 打断点。依次查看会话是否存在、目标 ID、请求 UUID、写入 ID。遇到并发问题时断点会改变调度，优先用并发测试复现。
3. 数据库查 POST_COMMENT.ID、POST_ID、REPLY_TO_ID 与 QUESTION.COMMENT_COUNT。页面显示错误而数据库正确时，查看 renderList 返回的 HTML 和 comment.js 的替换逻辑。

| 现象 | 最快的排查路径 |
| --- | --- |
| 首页 404 | 确认 8887 对应这个进程，检查包扫描和 IndexController 映射 |
| 模板里原样显示表达式 | 检查是不是直接打开磁盘 HTML，控制器是否返回视图 |
| 图片 404 | 确认该帖有 IMAGE_TYPE，检查资源 URL 和生成的投影 Mapper |
| 首次连接看不到旧数据 | 核对进程工作目录、JDBC URL、文件路径与活动配置 |
| H2 文件被占用 | 停止其他持有同一文件的连接；不要删除正在使用的数据库文件 |
| 登录后刷新又变成访客 | 确认 SESSION、域名和 JDBC 会话表，检查启动日志中的会话读取异常 |
| 控制台出现 Unsafe 警告 | 确认第三方库来源，再检查最终构建结果和实际异常；它本身不能解释 OAuth 拒绝授权码 |
| 修改页面看不到效果 | 检查 Network 返回的 JS，重新编译资源，再强制刷新；检查是否运行了旧 JAR |

## 5. 构建可执行包

~~~powershell
.\mvnw.cmd clean package
Get-ChildItem .\target\*.jar
java -jar .\target\community-0.0.1-SNAPSHOT.jar
~~~

以实际构建文件名为准。先停止占用同一端口或 H2 文件的开发实例。clean 会清除 target，包括临时生成器数据库；默认业务库在 data。用 java -jar 从不同目录启动时，外部配置和相对数据库路径也会跟着改变。

新环境部署前，备份已有数据库并在副本验证 V1 至当前版本的迁移路径。检查回调地址、凭据来源、数据库写权限、日志里的个人资料和实际使用的 JDK。当前配置适合单机学习，不应直接推断为已经具备生产高可用能力。

## 6. 提交前检查

~~~powershell
git status --short
git diff --stat
git diff --check
git diff --cached
~~~

按具体路径选择要提交的源码、迁移、测试和文档。检查 data 下的数据库文件、trace 日志、target 和本地密钥是否混入。已有文件若已经被 Git 跟踪，仅添加 .gitignore 不会自动忽略它的后续变化。提交说明最好写清行为变化、原因和验证方式。

**结业练习** 在单独分支给个人中心增加一个「我的评论」栏目。先用一句话定义它与「回复我的评论」有何差别，再画出查询条件、分页单位、入口和空状态。写两个账号的隔离测试，复用 PageWindow、pagination.html 和现有评论定位接口。完成后检查是否需要新表，能用现有 AUTHOR_ID 表达的关系就无需额外复制数据。

## 源码索引

- [CommentAjaxTests.java](../src/test/java/com/_596/community/CommentAjaxTests.java)
- [CommunityApplicationTests.java](../src/test/java/com/_596/community/CommunityApplicationTests.java)

---

[返回目录](README.md) · [回顾第一章](01-start.md)
