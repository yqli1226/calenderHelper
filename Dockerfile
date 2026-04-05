# 1. 使用 Eclipse Temurin JRE 17（Docker Hub 官方 openjdk 镜像已不可拉，改用 Temurin）
FROM eclipse-temurin:17-jre-jammy

# 2. 设置工作目录
WORKDIR /app

# 3. 将 Maven 打包生成的 jar 包复制到镜像中
# 注意：target/*.jar 匹配你打包后的文件名
COPY target/*.jar app.jar

# 4. 设置系统时区为东八区（非常重要：防止日历时间差 8 小时）
RUN ln -sf /usr/share/zoneinfo/Asia/Shanghai /etc/localtime

# 5. 暴露端口（与 application.yml 中的 server.port 一致）
EXPOSE 8080

# 6. 启动命令
ENTRYPOINT ["java", "-jar", "app.jar"]