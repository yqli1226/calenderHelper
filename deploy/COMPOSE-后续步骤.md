# Docker Compose 部署：首次与日常

部署目录约定：**`/opt/calendar-helper`**（与 `.github/workflows/deploy.yml` 中一致）。

## 你需要完成的动作

### 1. 首次：准备目录与仓库

```bash
mkdir -p /opt/calendar-helper
cd /opt/calendar-helper
git clone <你的仓库 HTTPS/SSH 地址> .
# 若已 clone，仅需：git pull
```

确保目录内存在 **`docker-compose.yml`**、**`compose.env.example`**。

### 2. 首次：生成 `.env`（机密，勿提交 Git）

```bash
cd /opt/calendar-helper
cp compose.env.example .env
nano .env   # 填写 MYSQL_*、JWT、飞书、DEEPSEEK_API_KEY 等
chmod 600 .env
```

### 3. 首次：登录私有镜像仓库

```bash
docker login ccr.ccs.tencentyun.com
```

（使用与 GitHub Secrets 中 TCR 一致的账号，或只读子账号。）

### 4. 若曾用单容器跑过应用：释放旧容器

```bash
docker stop calendar-helper 2>/dev/null || true
docker rm calendar-helper 2>/dev/null || true
```

### 5. 首次验证：本地拉栈

```bash
cd /opt/calendar-helper
docker compose pull
docker compose up -d
docker compose ps
docker compose logs -f calendar-helper
```

---

## 日常发布

向 **`master`**（或你在 workflow 里配置的分支）**push** 后，GitHub Actions 会 **构建并推送应用镜像**，再在服务器执行 **`git pull` + `docker compose pull` + `docker compose up -d`**。

你一般**无需**再手动操作；若 CI 改了 `docker-compose.yml`，请保证服务器该目录已 **`git pull`**（流水线里已含 `git pull`，clone 在 `/opt/calendar-helper` 时生效）。

---

## 说明

- **Redis / MySQL** 仅暴露在 Compose 默认网络内，**未映射**宿主机 6379/3306，请勿对公网开放。
- 当前应用主类仍 **排除** `DataSourceAutoConfiguration` 时，**JDBC 变量**不会真正建连；启用库表需改代码后再用同一 Compose。
- 更多键名见 `docs/env/.env`（模板）与 `docs/配置与占位说明.md`（若文档目录未忽略仓库，请从本仓库对应路径查看）。
