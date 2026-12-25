#!/usr/bin/env node
// 为一个已经存在的 issue 手动启动 T3 的 solo-fix 工作流。
//
// 背景：T3 的 issues.opened 触发器只在扫描时把「createdAt >= 游标且已带 agent-fix」的 issue 当作新工作，
// 并把游标推到该 issue 的 createdAt；因此给创建更早的 issue 后补 agent-fix 不会自动触发。
// 本脚本用 gh 读取 issue，构造与触发器等价的 Issue payload 和幂等 key，再调用 `t3 workflow start`。
import { execFileSync, spawnSync } from "node:child_process";
import { existsSync, readFileSync } from "node:fs";
import { basename, resolve } from "node:path";
import { fileURLToPath } from "node:url";

const WORKFLOW = "solo-fix";
const TRIGGER_LABEL = "agent-fix";

// 默认项目取主仓库根目录：在 worktree 里运行时也能解析到 T3 中登记的项目路径，而不是 worktree 路径。
function defaultProject() {
  const scriptRoot = resolve(fileURLToPath(new URL("../", import.meta.url)));
  try {
    const commonDir = execFileSync("git", ["-C", scriptRoot, "rev-parse", "--git-common-dir"], { encoding: "utf8" }).trim();
    const gitDir = resolve(scriptRoot, commonDir);
    if (basename(gitDir) === ".git") return resolve(gitDir, "..");
  } catch {}
  return scriptRoot;
}

const DEFAULT_PROJECT = defaultProject();

function fail(message) {
  console.error(message);
  process.exit(1);
}

function usage() {
  return [
    "用法：node tools/trigger-agent-fix.mjs <issue 编号|issue 链接> [选项]",
    "",
    "为已有 issue 手动启动 T3 的 solo-fix 工作流（要求 issue 处于 open 且带 agent-fix 标签）。",
    "前置条件：gh 已登录；T3 服务在运行，且当前仓库已作为 T3 项目添加。",
    "",
    "选项：",
    "  --project <路径>        T3 项目路径（默认：本仓库根目录）",
    "  --project-id <id>       直接指定 T3 项目 ID（默认通过 `t3 thread list` 查找）",
    "  --project-title <名称>  T3 项目标题（默认：项目目录名）",
    "  --dry-run               只打印将使用的幂等 key 和 payload，不启动流程",
    "  -h, --help              显示本帮助",
    "",
    "示例：",
    '  node tools/trigger-agent-fix.mjs 16',
    '  node tools/trigger-agent-fix.mjs https://github.com/ZeroHomers0/beacon/issues/16 --dry-run',
  ].join("\n");
}

function parseArgs(argv) {
  const opts = { issue: null, project: DEFAULT_PROJECT, projectId: null, projectTitle: null, dryRun: false, help: false };
  for (let i = 0; i < argv.length; i++) {
    const arg = argv[i];
    if (arg === "-h" || arg === "--help") opts.help = true;
    else if (arg === "--dry-run") opts.dryRun = true;
    else if (arg === "--project") opts.project = resolve(needValue(argv, ++i, arg));
    else if (arg === "--project-id") opts.projectId = needValue(argv, ++i, arg);
    else if (arg === "--project-title") opts.projectTitle = needValue(argv, ++i, arg);
    else if (/^(?:https:\/\/github\.com\/[^/\s]+\/[^/\s]+\/issues\/)?#?\d+\/?$/.test(arg)) {
      opts.issue = arg.match(/(\d+)\/?$/)[1];
    } else fail(`未知参数：${arg}\n\n${usage()}`);
  }
  if (!opts.help && !opts.issue) fail(usage());
  return opts;
}

function needValue(argv, index, flag) {
  const value = argv[index];
  if (value === undefined || value.startsWith("--")) fail(`${flag} 需要一个值`);
  return value;
}

function text(value) {
  return typeof value === "string" ? value.trim() : "";
}

function run(command, args, options = {}) {
  const result = spawnSync(command, args, { encoding: "utf8", timeout: 60000, ...options });
  if (result.error) throw new Error(`${command} 无法执行：${result.error.message}`);
  if (result.status !== 0) {
    const detail = text(result.stderr) || text(result.stdout);
    throw new Error(`${command} ${args.join(" ")} 失败（退出码 ${result.status}）${detail ? `：${detail}` : ""}`);
  }
  return result.stdout;
}

// t3.cmd 在 Windows 上无法通过 shell 安全传递含引号和空格的 JSON 参数；
// 读取 launcher 中固定的 Electron + bin.mjs 路径，直接以参数数组启动（Electron 以 Node 模式运行）。
function t3Invocation() {
  const env = { ...process.env };
  if (process.platform !== "win32") return { command: "t3", prefix: [], env };
  const found = spawnSync("where", ["t3"], { encoding: "utf8" });
  const candidates = (found.stdout || "").split(/\r?\n/).map(line => line.trim()).filter(Boolean);
  const exe = candidates.find(path => path.toLowerCase().endsWith(".exe"));
  if (exe) return { command: exe, prefix: [], env };
  const cmdPath = candidates.find(path => path.toLowerCase().endsWith(".cmd"))
    ?? resolve(env.USERPROFILE ?? "", ".t3", "bin", "t3.cmd");
  if (!existsSync(cmdPath)) throw new Error("找不到 t3 命令；请确认已安装并启动 T3 Code，或使用 --dry-run 只生成 payload。");
  const text = readFileSync(cmdPath, "utf8");
  const match = text.match(/"([^"\r\n]+\.exe)"\s+"([^"\r\n]+bin\.mjs)"/i);
  if (!match) throw new Error(`无法解析 ${cmdPath} 中的 T3 启动路径；请升级 T3 Code，或手动执行 t3 workflow start。`);
  const home = text.match(/if not defined T3CODE_HOME set "T3CODE_HOME=([^"\r\n]+)"/i);
  env.ELECTRON_RUN_AS_NODE = "1";
  env.T3CODE_DESKTOP_CLI_LAUNCHER = "1";
  if (!env.T3CODE_HOME && home) env.T3CODE_HOME = home[1];
  return { command: match[1], prefix: [match[2]], env };
}

function runT3(args) {
  const { command, prefix, env } = t3Invocation();
  return run(command, [...prefix, ...args], { env });
}

function repoFromOrigin(project) {
  let remote;
  try {
    remote = execFileSync("git", ["-C", project, "remote", "get-url", "origin"], { encoding: "utf8" }).trim();
  } catch (error) {
    throw new Error(`读取 ${project} 的 git origin 失败：${text(error.stderr) || error.message}`);
  }
  const match = remote.replace(/\.git$/, "").match(/github\.com[:/]([^/\s]+\/[^/\s]+)$/);
  if (!match) throw new Error(`无法从 origin（${remote}）解析 GitHub 仓库，仅支持 github.com。`);
  return match[1];
}

function resolveProjectId(project) {
  const list = JSON.parse(runT3(["thread", "list", "--project", project, "--json"]) || "[]");
  const found = Array.isArray(list) && list.length > 0 ? list[0].projectId : null;
  if (!found) {
    throw new Error(`无法确定 ${project} 的 T3 项目 ID（该项目还没有任何会话）；请用 --project-id 指定。`);
  }
  return found;
}

function main() {
  const opts = parseArgs(process.argv.slice(2));
  if (opts.help) {
    console.log(usage());
    return;
  }
  if (!existsSync(opts.project)) fail(`项目路径不存在：${opts.project}`);
  const repo = repoFromOrigin(opts.project);
  let issue;
  try {
    issue = JSON.parse(execFileSync("gh", ["api", `repos/${repo}/issues/${opts.issue}`], {
      encoding: "utf8",
      timeout: 60000,
      stdio: ["ignore", "pipe", "pipe"],
    }));
  } catch (error) {
    fail(`读取 ${repo}#${opts.issue} 失败：${text(error.stderr) || error.message}`);
  }
  if (issue.pull_request) fail(`#${opts.issue} 是 pull request，不是 issue。`);
  if (issue.state !== "open") fail(`#${opts.issue} 当前状态是 ${issue.state}，只处理 open 的 issue。`);
  const labels = (issue.labels ?? []).map(label => typeof label === "string" ? label : label.name);
  if (!labels.includes(TRIGGER_LABEL)) {
    fail(`#${opts.issue} 没有 ${TRIGGER_LABEL} 标签；请先在 GitHub 上补打 ${TRIGGER_LABEL}（并去掉 needs-me）再运行。`);
  }

  const projectId = opts.projectId ?? resolveProjectId(opts.project);
  const projectTitle = opts.projectTitle ?? basename(opts.project);
  const payload = {
    tracker: "github",
    host: "github.com",
    scope: repo,
    key: String(issue.number),
    displayKey: `#${issue.number}`,
    title: issue.title,
    url: issue.html_url,
    author: {
      login: issue.user?.login ?? "ghost",
      name: null,
      avatarUrl: issue.user?.avatar_url ?? "",
    },
    state: { category: "open", name: "Backlog" },
    createdAt: issue.created_at,
    updatedAt: issue.updated_at,
    closedAt: null,
    assignees: (issue.assignees ?? []).map(user => ({
      login: user.login,
      name: null,
      avatarUrl: user.avatar_url ?? "",
    })),
    labels: (issue.labels ?? []).map(label => ({
      name: typeof label === "string" ? label : label.name,
      color: typeof label === "string" ? "" : label.color ?? "",
    })),
    commentCount: issue.comments ?? 0,
    projectId,
    projectTitle,
  };
  // 与 T3 触发器生成幂等 key 的格式保持一致：trigger:<workflow>/<triggerId>:<issue url>，
  // 其中 triggerId = JSON.stringify([kind, project, labels, query])。这样同一 issue 不会重复跑。
  const triggerId = `${WORKFLOW}/${JSON.stringify(["issues", opts.project, [TRIGGER_LABEL], ""])}`;
  const key = `trigger:${triggerId}:${payload.url}`;

  if (opts.dryRun) {
    console.log(JSON.stringify({ workflow: WORKFLOW, key, payload }, null, 2));
    return;
  }

  const output = runT3(["workflow", "start", WORKFLOW, "--key", key, "--input", JSON.stringify(payload), "--json"]);
  let started;
  try {
    started = JSON.parse(output);
  } catch {
    fail(`无法解析 t3 workflow start 的输出：${output}`);
  }
  const run = started.run;
  const active = run.status === "running" || run.status === "waiting" || run.status === "paused";
  console.log(`${active ? "已启动" : "已存在"} ${run.workflow} 工作流（issue #${issue.number}）：${run.runId}`);
  console.log(`状态：${run.status}${run.title ? `｜标题：${run.title}` : ""}`);
  console.log(`用 \`t3 workflow show ${run.runId}\` 或 T3 Workflows 面板查看进度。`);
}

try {
  main();
} catch (error) {
  fail(error.message);
}
