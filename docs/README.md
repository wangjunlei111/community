# 596 游戏社区 · 开发手册

**Spring Boot　/　MyBatis　/　H2　/　Thymeleaf**　 ·　数据库迁移 V1–V13

从一个能返回 HTML 的页面出发，跟着一篇游戏帖子走完登录、发布、互动和维护的全过程。文中的账号与帖子编号均为示例。

> **这次更新**　[讨论串与点赞](06-comments.md)　·　[不刷新页面登录](03-login.md)　·　[迁移与回填](02-storage.md)　·　[验证清单](09-testing.md)

## 学习路线

### 01　从浏览器走到数据库

- [第一章　运行与搭建](01-start.md)　从空目录写出一个 MVC 页面。
- [第二章　数据层](02-storage.md)　分清三种 ID，理解 Flyway 和代码生成。
- [第三章　身份与权限](03-login.md)　追踪 OAuth、会话和弹窗登录。

### 02　跟着用户完成一次操作

- [第四章　发帖与编辑](04-publish.md)　处理图片、权限、回填和重复提交。
- [第五章　首页与个人中心](05-pages.md)　理解标签、筛选和分页。
- [第六章　评论与讨论串](06-comments.md)　展开回复、跨页定位、点赞和删除。

### 03　让项目稳定运行

- [第七章　阅读量与异常处理](07-views-errors.md)　理解计数窗口和统一错误码。
- [第八章　重构与代码质量](08-clean-code.md)　从职责划分到 SQL 执行计划。
- [第九章　测试和交付](09-testing.md)　从断点调试到打包交付。

## 先建立一张全局图

~~~mermaid
flowchart TD
    Browser[浏览器] --> MVC[Spring MVC 路由与拦截器]
    MVC --> Controller[Controller 接收参数]
    Controller --> Service[Service 组织业务和事务]
    Controller --> Mapper[Mapper 执行 SQL]
    Service --> Mapper
    Mapper --> H2[(H2)]
    Controller --> Provider[GithubProvider]
    Provider --> GitHub[GitHub]
    Controller --> View[Thymeleaf 整页或片段]
    View --> Browser
    Controller --> JSON[JSON 接口]
    JSON --> Browser
    MVC --> Advice[全局异常处理]
    Advice --> Browser
~~~

以帖子 42 为例，先打开详情，观察帖子正文和评论列表怎样进入同一个页面。再点击回复，观察本地表单如何变化。最后发送并查看一条 HTTP 请求如何同时完成保存和局部渲染。**每次只追一条路径**，先看谁调用了谁，再看每个方法如何实现。

## 按问题查找

|我在浏览器做什么|从哪里开始读|关键检查点|
|---|---|---|
|点站点名称回首页|[首页与个人中心](05-pages.md)|IndexController.index、列表筛选、模板变量|
|点击登录后回首页|[登录与会话](03-login.md)|state、授权码、资料保存、session.user|
|上传图片或改标题|[发帖与编辑](04-publish.md)|表单令牌、作者校验、changeImage|
|点击回复或取消|[评论全流程](06-comments.md)|回复目标、草稿和事件委托|
|收到评论后点进旧帖子|[讨论串分页](06-comments.md)|两层分页、自动展开和高亮|
|连续刷新阅读数不变|[阅读窗口](07-views-errors.md)|会话摘要、MERGE、累计值|
|加一列或重跑生成器|[数据层](02-storage.md)|先迁移，再生成，再检查手写投影|
|发现重复代码或慢查询|[重构示例](08-clean-code.md)|固定行为、明确职责、检查执行计划|
|准备提交或跑 JAR|[测试与交付](09-testing.md)|数据隔离、构建产物、工作目录|

## 学习时怎样区分现状与练习

章节中的「最小版本」「简化 SQL」「教学反例」用于理解核心步骤，完整实现以链接的源码为准。当前实现支持单张 JPG/PNG、一个字符串标签、一级评论与串内回复独立分页、评论点赞与删除、按会话统计阅读量。导航搜索框、关注计数字段和个人中心徽章不等于已实现全文检索、关注关系或已读通知。练习题提出的新功能没有加入业务代码。

在 IDEA 里打开 Markdown 预览即可阅读；若预览器不渲染 Mermaid，图后的文字、表格和编号步骤也覆盖相同的执行流程。
