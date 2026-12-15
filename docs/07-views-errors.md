# 7. 阅读量、事务、定时清理和异常处理

[学习目录](README.md) · 上一章 [一条回复怎样保存、分页、定位和高亮](06-comments.md)

同一用户连续刷新页面，为什么阅读数没有一直涨？先在 PostController.post 找到 request.getMethod 的判断。

普通详情 GET 请求成功后调用 recordView，登录状态同步请求会跳过计数。HEAD 请求、配图请求和评论片段请求不会执行这条路径。定位接口返回重定向，浏览器跟随后请求的有效详情 GET 仍会经过判断。

## 1. 两张表分别回答两个问题

- `QUESTION.VIEW_COUNT` 记录帖子累计阅读量。旧阅读窗口被清理后，累计值仍保留。
- `POST_VIEW_WINDOW` 记录某篇帖子与某个浏览会话最近一次被计入的时间。联合主键是 POST_ID、VIEWER_KEY。后者是 32 字节的 SHA-256 摘要。

第一次访问时 getViewerKey 使用当前会话 ID 的 UTF-8 字节计算摘要，写入会话属性 postViewerKey。

后续优先取已保存的摘要，OAuth 登录更换会话 ID 后，保留下来的同一会话属性仍可复用。新浏览器、新会话或真正过期后重新开始会产生另一把键。这套指标按会话计数，不代表全站独立用户数。

假设帖子 42 开始有 50 次阅读，A 与 B 是两个会话。

| 时间 | 操作 | 结果 | 原因 |
| --- | --- | ---: | --- |
| 10:00 | A 首次进入 | 51 | 插入窗口记录 |
| 10:05 | A 刷新 | 51 | 未达到 30 分钟 |
| 10:29 | A 再次刷新 | 51 | 窗口仍以 10:00 为基准 |
| 10:29 | B 打开 | 52 | 不同会话 |
| 10:30 | A 打开 | 53 | 满足小于或等于截止时间 |

10:29 那次刷新不会把 A 的起点延后。理解这一点，才能区分「距上次计数满 30 分钟」和「连续 30 分钟无人访问」。

## 2. 一次访问怎样避免并发重复加一

在 PostViewMapper.markVisit 中找 MERGE。它用帖子和会话键匹配，没记录就插入，匹配且过期才更新。命中未过期行时不执行写入。

Service 根据影响行数决定是否累加。两个第一次访问同时到达时可能竞争相同主键，捕获对应的 DuplicateKeyException 后，输掉竞争的请求按未计数处理。

~~~sql
SELECT VIEW_COUNT FROM FINAL TABLE (
    UPDATE QUESTION
    SET VIEW_COUNT = VIEW_COUNT + 1
    WHERE ID = #{postId}
)
~~~

数据库直接执行加一并返回更新后的值。假如两个不同会话都先在 Java 读到 50，各自计算 51 再覆盖写入，就会丢掉一次更新。

当前表达式让数据库在更新同一行时完成累加。没有资格新增阅读的分支只查最新数值。两条分支都给模板 detailViewCount，避免显示更新前的旧值。

recordView 的事务覆盖窗口标记与累计更新，防止一个成功另一个失败。不要随意把它改为类内私有方法再自行调用，Spring 常规代理方式需要经过代理入口才应用事务。

## 3. 清理任务是为了控制表的体积

启动类上的 @EnableScheduling 让 @Scheduled 生效。clearExpiredWindows 首次延迟 30 分钟，之后按 fixedDelay 在上一次执行完成后再等待 30 分钟。

它删除截止时间之前及恰好达到边界的窗口。V11 的 COUNTED_AT 索引对应这次范围查询。

如果清理任务暂时没有执行，访问时 MERGE 仍会检查时间差。若任务先删除过期行，下次则走插入分支。不要把阅读量重新统计成窗口表行数。

`CONDITION EVALUATION DELTA` 在开发重启后可能出现，表示自动配置条件的变化。例如启用调度后平台线程调度器匹配，虚拟线程分支不匹配。单凭 Negative matches 不能判断启动失败。继续找 Started、APPLICATION FAILED TO START、首个有意义的 Caused by。

## 4. 统一错误码怎样从 Java 传到浏览器

打开 [ErrorCode.java](../src/main/java/com/_596/community/exception/ErrorCode.java)。每个枚举项将一个稳定的业务编号、默认 HTTP 状态、可公开的中文提示放在一起。

业务代码只需要抛出 `new PageException(ErrorCode.POST_NOT_FOUND)`。页面和接口都通过异常携带的枚举读取信息，修改文案不需要在 JS 中同步改字符串判断。

| 业务码 | HTTP | 含义与页面动作 |
| --- | --- | --- |
| 0 | 200 | JSON 提交成功，data 保存评论 ID |
| 1001、1005 | 401 | 会话失效或账号不存在，保留输入并提供新窗口登录入口 |
| 1002 | 403 | 非作者不能编辑帖子 |
| 1003、1004 | 403 | 评论、编辑表单令牌失效，刷新前先复制草稿 |
| 1006 | 404 | 个人中心栏目不存在 |
| 2001、2002 | 404 | 帖子或配图不存在，帖子失效时提示保存草稿 |
| 3001 | 404 | 评论目标无效，解除回复关系并保留草稿 |
| 3002 | 400 | 评论长度不合规，提示修改正文 |
| 3003 | 409 | 相同提交编号与已有内容冲突，核对后刷新 |
| 3004 | 403 | 尝试删除其他用户的评论，服务端拒绝 |
| 4000、4003、4004、4005、4013、4015、4099 | 沿用框架状态 | 参数、权限、资源、方法、大小、媒体类型及其他请求错误 |
| 5001 | 5xx | 服务器异常，详细原因只写入服务端日志 |

**同一个 404 为什么有不同处理？** 假设提交给帖子 42 的回复目标已消失。回复时先锁定同帖有效目标。若帖子仍在，目标不存在、已删除或属于其他帖子会得到 3001。直接在不存在的帖子下发一级评论会得到 2001。旧 JSON 接口请求 Accept: application/json 时会收到类似下列结果。

~~~json
{"success":false,"code":3001,"message":"这条评论不存在，或不属于当前帖子。","data":null}
~~~

页面实际使用的 ajax=fragment 请求成功时仍然返回评论列表。失败时，error.html 将同一编号放进 `#error-message` 的 `data-code`。

comment.js 的 showError 读取编号并选择动作。失效回复不会自动作为普通评论重新发送。用户主动点取消仍会清空正文。添加新错误时应先分配未使用的编号，再在业务层抛出，最后分别断言页面与 JSON 的状态和编号。

## 5. 异常如何变成用户能读懂的结果

沿着不存在的帖子做一次练习。findPost 返回 null，控制器抛出 PageException，携带 ErrorCode.POST_NOT_FOUND，由枚举提供 HTTP 404、业务码 2001 和中文提示。

GlobalExceptionHandler 用 @ControllerAdvice 集中注册处理器，以 @ExceptionHandler 匹配异常及客户端接受的响应类型。

| 场景 | HTTP 状态 | 处理意图 |
| --- | ---: | --- |
| 空评论、参数转换错误 | 400 | 修改输入再发送 |
| 异步请求会话失效 | 401 | 重新登录 |
| 过期表单、编辑他人帖子 | 403 | 重新获取合法表单或拒绝操作 |
| 帖子、配图或评论不存在 | 404 | 不要继续执行写入 |
| 相同评论编号有不同内容 | 409 | 检查旧提交，重新获取表单 |
| 超过请求体限制 | 413 或框架对应状态 | 缩小文件，结合异常类别判断 |
| 未预料的服务器异常 | 500 | 对外提供固定提示，对内记录异常 |

HTML 处理器返回 ModelAndView，设置响应状态和 status、errorCode、errorMessage，再用 error.html 渲染。

JSON 处理器返回 ResponseEntity 和 ResultDTO.error。Spring 已经确定状态与响应头时，resolveStatus 尽量保留。普通表单中的可修正错误也可能直接返回原模板，不能只看有没有抛异常。

当前评论脚本要求 HTML，失败时先尝试读取 JSON 的 message，再用 DOMParser 从错误页取 #error-message，最后回退到通用提示。它把错误通过 .text() 放进 DOM，避免直接把整份错误页插进帖子。

**验证** 浏览器打开 `/posts/999999999`（确认该 ID 不存在）。再用 PowerShell 请求 JSON。两次都应检查 HTTP 状态，不能只看文字。

~~~powershell
curl.exe -i -H "Accept: text/html" http://localhost:8887/posts/999999999
curl.exe -i -H "Accept: application/json" http://localhost:8887/posts/999999999
~~~

故障定位时先问哪一步发现了问题、调用方还能否恢复。有明确恢复动作时就地处理，例如保留发布草稿。跨接口都要做的状态转换交给全局处理器。不要用 catch(Exception) 静默返回成功。

## 源码索引

- [PostViewService.java](../src/main/java/com/_596/community/service/PostViewService.java)
- [PostViewMapper.java](../src/main/java/com/_596/community/mapper/PostViewMapper.java)
- [PageException.java](../src/main/java/com/_596/community/exception/PageException.java)
- [GlobalExceptionHandler.java](../src/main/java/com/_596/community/exception/GlobalExceptionHandler.java)
- [ResultDTO.java](../src/main/java/com/_596/community/dto/ResultDTO.java)
- [error.html](../src/main/resources/templates/error.html)

---

[返回目录](README.md) · 下一章 [怎样把能跑的代码写得更清楚](08-clean-code.md)
