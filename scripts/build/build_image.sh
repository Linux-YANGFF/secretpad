#!/bin/bash
#
# Copyright 2023 Ant Group Co., Ltd.
#
# Licensed under the Apache License, Version 2.0 (the "License");
# you may not use this file except in compliance with the License.
# You may obtain a copy of the License at
#
#   http://www.apache.org/licenses/LICENSE-2.0
#
# Unless required by applicable law or agreed to in writing, software
# distributed under the License is distributed on an "AS IS" BASIS,
# WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
# See the License for the specific language governing permissions and
# limitations under the License.
#

set -e

# 参数处理
EXPORT_TAR=${1:-false}  # 第一个参数控制是否导出tar包
GITHUB_FLAG=${2:-true}  # 第二个参数控制github_flag

./scripts/build/build.sh ${GITHUB_FLAG}

DATETIME=$(date +"%Y%m%d%H%M%S")
git fetch --tags
# shellcheck disable=SC2046
# shellcheck disable=SC2006
VERSION_TAG="$(git describe --tags $(git rev-list --tags --max-count=1))"
commit_id=$(git log -n 1 --pretty=oneline | awk '{print $1}' | cut -b 1-6)
tag=${VERSION_TAG}-${DATETIME}-"${commit_id}"

# 支持自定义镜像名称和版本
IMAGE_NAME=${IMAGE_NAME:-"secretpad"}
if [ -n "$CUSTOM_VERSION" ]; then
    VERSION=$CUSTOM_VERSION
    local_image=${IMAGE_NAME}:${VERSION}
else
    local_image=${IMAGE_NAME}:${tag}
    VERSION=${tag}
fi

echo "Building image: $local_image"
echo "commit_id: $commit_id"

BUILDER_EXISTS=$(
	docker buildx inspect secretpad_image_buildx >/dev/null 2>&1
	echo $?
)

if [ "$BUILDER_EXISTS" -eq 0 ]; then
	echo "existing buildx builder: secretpad_image_buildx"
	docker buildx use secretpad_image_buildx
else
	echo "creating new buildx builder: secretpad_image_buildx"
	docker buildx create --name secretpad_image_buildx --use
fi

if [[ "$GITHUB_FLAG" == "true" ]]; then
	echo "github_flag is true"
	docker buildx build \
		--platform linux/amd64 \
		--tag "${local_image}" \
		-f ./build/Dockerfiles/anolis.Dockerfile . \
		--load
fi

# 如果指定导出tar包
if [[ "$EXPORT_TAR" == "true" ]]; then
    # 创建images目录（如果不存在）
    mkdir -p images
    
    # 定义tar文件名
    if [ -n "$CUSTOM_VERSION" ]; then
        TAR_FILE="images/${IMAGE_NAME}-${VERSION}.tar"
    else
        # 使用简化的版本号作为文件名
        SIMPLE_VERSION=$(echo "$VERSION_TAG" | sed 's/^v//')
        TAR_FILE="images/${IMAGE_NAME}-${SIMPLE_VERSION}.tar"
    fi
    
    echo "导出镜像为 tar 文件: $TAR_FILE..."
    docker save "${local_image}" > "$TAR_FILE"
    
    echo "✅ Docker 镜像已保存为 $TAR_FILE"
    echo "文件大小: $(du -h "$TAR_FILE" | cut -f1)"
    
    # 标记镜像以便后续使用
    if [ -n "$CUSTOM_VERSION" ]; then
        docker tag "${local_image}" "${IMAGE_NAME}:latest"
        echo "已标记镜像为 ${IMAGE_NAME}:latest"
    fi
else
    echo "镜像构建完成: $local_image"
    echo "如需导出tar包，请使用: $0 true"
fi
