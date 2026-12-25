# Beacon 项目约定

## 开发前必须阅读

- [API.md](API.md)：唯一的接口、字段和小组件发送格式参考。
- [FRONTEND_GUIDELINES.md](FRONTEND_GUIDELINES.md)：现有双UI风格、各类组件、页面布局、保存交互与小组件样式约束。
- [BACKEND_GUIDELINES.md](BACKEND_GUIDELINES.md)：Go/Workers协议一致性、权限、事务、迁移和验证要求。
- [REPOSITORY_GUIDELINES.md](REPOSITORY_GUIDELINES.md)：根目录职责、临时目录、禁止提交内容及提交前检查。

新增功能先检查同类代码和公共组件，不自行重设计。API或UI规则变化同步对应规范。临时脚本放`.tmp-*/`，构建/截图放`artifacts/`，设计草稿放`docs/design/`，均不得提交；不得通过强制添加或跳过检查绕过。提交前运行 `node tools/check-repository.mjs` 与 `node tools/check-docs.mjs`，并检查暂存diff。保留用户未提交的改动，提交/推送/部署按用户授权分别执行。

## PR 与自动合并闭环（agent 必读）

所有改动走分支和 PR，不要直接推送 `main`（用户明确要求时除外）。一个 PR 只解决一个独立问题：在独立分支或 worktree 上改动，完成后用 `gh pr create --base main` 开 PR，标题用 conventional commit 风格；正文写清「问题 / 改动 / 验证证据」——缺陷修复必须附基线提交上的复现（命令与失败输出）和修复后的通过证据，纯文档或不涉及运行时行为的改动写 `Tests kept: none` 并说明原因；正文末尾单独一行写 `Closes <issue 链接>` 关联 issue（合并时自动关闭）。正文里的命令、测试类名和输出必须是实际运行过的原文；随行为改动同步受影响的规范段落，一并放在同一 PR。合并方式统一 squash。

T3 的 `solo-fix` 工作流只对「创建时就带 `agent-fix`」的新 issue 自动触发，且游标按 issue 创建时间推进；给已有 issue 补打 `agent-fix`（例如定时 Bug 扫描先标了 `needs-me`）时，若之后已有更新的 issue 触发了流程，自动触发不会再命中它。此时在仓库根目录运行 `node tools/trigger-agent-fix.mjs <issue 编号或链接>` 手动启动同一条修复流程（要求 issue 为 open 且已带 `agent-fix`；`--dry-run` 只打印 payload；幂等 key 与触发器一致，同一 issue 不会重复启动）。

PR 打开后执行 `gh pr merge --auto --squash --delete-branch`，并在 issue 下评论一行 PR 链接（`gh issue comment <issue 链接> --body "已开 PR：<链接>"`）；不要用 `--admin`、`--no-verify`、强推或直接推 `main` 绕过。必需检查（`Check` 构建门禁与 `policy` 规范检查）全绿后 GitHub 自动合并。CI 失败先在同一个 PR 上修复再推；同一个 PR 连续失败 2 次就停手，在 PR 评论说明卡点和已尝试的改法、打 `needs-me` 标签，等用户处理。

以下改动不自动合并：产品默认行为或默认配置、权限/鉴权/安全、存储或数据库迁移与数据兼容、CI/发布/签名/部署配置，以及只修改本文件、`AGENTS.md` 或根目录规范文档本身（随行为改动同步规范段落的不在此列）。这类 PR 在正文写清影响面并打 `needs-me` 标签，等用户确认后再合并。

## UI 改动验收

涉及页面、布局、样式、主题、图标或小组件外观的改动，除自动化测试外还要在本地模拟器验收：启动 AVD `Medium_Phone_API_37.0`（`%ANDROID_HOME%\emulator\emulator.exe`，也可用 T3 的 device 工具），安装 debug 包并打开受影响页面，修复前后各至少截一张目标页面截图存入 `artifacts/ui/<issue>/`（不提交，只用脱敏测试数据），自己看截图确认布局、对齐、溢出、配色与双主题正确，并把截图路径和结论写进 PR 的验证证据。模拟器或截图失败时重试一次，仍失败就在 PR 说明原因后继续，不要卡住。`tools/verify-android-ui.ps1` 可辅助构建和跑相关 UI 测试，但它不启动模拟器、不截图。模拟器优先用 T3 device 工具或以分离进程启动（PowerShell `Start-Process`、bash `nohup … & disown`），不要把 `emulator …` 作为常驻后台命令留在会话里；验收完成后用 `adb emu kill` 关闭本次启动的模拟器（开跑前已在线的设备不要关）。


## 任务进度通知（Beacon 推送，当前仅在测试）

`beacon` MCP 服务已注册在**当前项目**（local 作用域，仅 D:\code\beacon 生效），源码在 `mcp/`。
在以下三种时机主动调用 `push_notification`，不要在每个提问里等用户说明，也不要每轮回复都推：

1. **里程碑达成**：构建通过、测试全绿、部署成功、迁移完成、重构收尾等可交付阶段。
2. **需要用户决策**：出现分叉且无法从代码、需求或惯例中确定；或即将执行难以撤销、影响外部的操作。
3. **任务结束或失败**：整轮任务完成，或失败、被阻塞、放弃某条路径。

不要推送：日常问答、单文件小改、只读查询、用户就在终端前看着的短交互；也不要在循环里高频推送，同一件事只推一条。

推送要求：

- `title` 用短名词短语（如「构建通过」「需要你选方案」「迁移失败」）。
- `body` 用 Markdown，结论先行，给关键数字（文件数、测试数、耗时、错误码）和下一步。
- 失败或需决策用 `priority: 8`，里程碑完成用 `5`，仅供参考用 `0`–`1`（仅保存）。
- 只推摘要，大段报告用 `body_file` 指向本机文件；不要包含密钥、令牌或真实消息正文。

Beacon 只能下发通知，不能读手机状态；服务端返回成功只表示已排队投递，省电模式下可能有分钟级延迟。

> 说明：全局 `~/.claude/CLAUDE.md` 里有一份相同规则。当前是项目内测试阶段，若两者同时生效导致重复推送，
> 请告知后删除全局那份；测试通过再把本规则移回全局。
