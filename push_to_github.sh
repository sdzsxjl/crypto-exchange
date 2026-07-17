#!/bin/bash
# 推送加密货币交易所代码到 GitHub
# 请先在 GitHub 上创建仓库: https://github.com/new
# 仓库名: crypto-exchange
# 描述: 全功能加密货币交易所 - React + Java Spring Boot

cd "f:/code/加密货币交易所"

# 设置远程仓库 (替换 YOUR_USERNAME 为你的 GitHub 用户名)
git remote add origin https://github.com/sdzsxjl/crypto-exchange.git

# 推送所有分支和标签
git push -u origin master --tags

echo "推送完成！请访问 https://github.com/sdzsxjl/crypto-exchange 查看代码"
