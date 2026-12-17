# MinIO 离线镜像补丁

本补丁用于云服务器无法访问 Docker Hub、拉取 MinIO 超时的场景。镜像已经按
服务器架构构建为 `linux/amd64`，服务器不需要 Maven、npm、Go 或互联网连接。

在原部署目录中执行：

```bash
tar -xzf /上传路径/chronos-minio-offline-patch-20261102.tar.gz -C .
sha256sum -c chronos-minio-linux-amd64.tar.gz.sha256
bash scripts/load-offline-images.sh
bash scripts/docker-deploy.sh
```

`docker-deploy.sh` 也会在镜像不存在时自动执行导入。手工执行导入命令的目的，
是可以在启动完整服务前单独确认镜像架构和完整性。

导入成功时应显示：

```text
PASS: [chronos/minio:RELEASE.2025-10-15T17-29-55Z] linux/amd64
```
