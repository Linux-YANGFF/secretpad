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

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[0;33m'
NC='\033[0m'

CTR_PREFIX="${USER}-kuscia"
P2P_PREFIX="${USER}-kuscia-autonomy"
LOG_SYSTEM_PREFIX="${USER}-log-system"
MYSQL_PREFIX="${USER}-mysql-shared"
NETWORK_NAME="kuscia-exchange"
# LOG_SYSTEM_NETWORK_NAME="log-system-network"  # 不再需要单独的网络

function print_usage() {
	echo "$(basename "$0") NETWORK_MODE [OPTIONS]
  NETWORK_MODE:
  center                  uninstall centralized network mode containers & volumes & network (if no p2p containers)
  p2p                     uninstall p2p network mode containers & volumes & network (if no center containers)
  all                     uninstall all containers & volumes & network (default)

  Common Options:
  -h                      show this help text"
}

function log() {
	local log_content=$1
	echo -e "${GREEN}${log_content}${NC}"
}

function log_error() {
	local log_content=$1
	echo -e "${RED}${log_content}${NC}" >&2
}

function log_hint() {
	local log_content=$1
	echo -e "${YELLOW}${log_content}${NC}"
}

function get_running_container_list() {
	local container_type=$1

	case "$container_type" in
	"p2p")
		container_list=$(docker ps --format '{{.Names}}' -f name=^"${P2P_PREFIX}")
		;;
	"center")
		container_list=$(docker ps --format '{{.Names}}' -f name=^"${CTR_PREFIX}" | grep -v ^"${P2P_PREFIX}")
		;;
	"all")
		container_list=$(docker ps --format '{{.Names}}' -f name=^"${CTR_PREFIX}")
		# 在all模式下，也包含运行中的log-system和mysql容器
		local running_log_containers=""
		local all_log_containers=$(get_log_system_containers)
		for container in $all_log_containers; do
			if docker ps --format '{{.Names}}' | grep -q "^${container}$"; then
				if [ -n "$running_log_containers" ]; then
					running_log_containers="${running_log_containers} ${container}"
				else
					running_log_containers="${container}"
				fi
			fi
		done
		if [ -n "$running_log_containers" ]; then
			if [ -n "$container_list" ]; then
				container_list="${container_list} ${running_log_containers}"
			else
				container_list="${running_log_containers}"
			fi
		fi
		;;
	esac

	echo "$container_list"
}

function get_all_container_list() {
	local container_type=$1

	case "$container_type" in
	"p2p")
		container_list=$(docker ps -a --format '{{.Names}}' -f name=^"${P2P_PREFIX}")
		;;
	"center")
		container_list=$(docker ps -a --format '{{.Names}}' -f name=^"${CTR_PREFIX}" | grep -v ^"${P2P_PREFIX}")
		;;
	"all")
		container_list=$(docker ps -a --format '{{.Names}}' -f name=^"${CTR_PREFIX}")
		# 在all模式下，也包含log-system和mysql容器
		local log_system_containers=$(get_log_system_containers)
		if [ -n "$log_system_containers" ]; then
			if [ -n "$container_list" ]; then
				container_list="${container_list} ${log_system_containers}"
			else
				container_list="${log_system_containers}"
			fi
		fi
		;;
	esac

	echo "$container_list"
}

function get_log_system_containers() {
	local log_system_containers=""
	
	# Get all log-system containers (including instance-specific ones)
	local all_log_containers=$(docker ps -a --format '{{.Names}}' | grep "^${LOG_SYSTEM_PREFIX}")
	for container in $all_log_containers; do
		if [ -n "$log_system_containers" ]; then
			log_system_containers="${log_system_containers} ${container}"
		else
			log_system_containers="${container}"
		fi
	done
	
	# Get mysql container
	if docker ps -a --format '{{.Names}}' | grep -q "^${MYSQL_PREFIX}$"; then
		if [ -n "$log_system_containers" ]; then
			log_system_containers="${log_system_containers} ${MYSQL_PREFIX}"
		else
			log_system_containers="${MYSQL_PREFIX}"
		fi
	fi
	
	echo "$log_system_containers"
}

function get_volume_list() {
	local volume_type=$1

	case "$volume_type" in
	"p2p")
		volume_list=$(docker volume ls --format '{{.Name}}' -f name=^"${P2P_PREFIX}")
		;;
	"center")
		volume_list=$(docker volume ls --format '{{.Name}}' -f name=^"${CTR_PREFIX}" | grep -v ^"${P2P_PREFIX}")
		;;
	"all")
		volume_list=$(docker volume ls --format '{{.Name}}' -f name=^"${CTR_PREFIX}")
		;;
	esac

	echo "$volume_list"
}

function check_running_containers() {
	local container_type=$1

	container_list=$(get_running_container_list "$container_type")

	if [ -n "$container_list" ]; then
		log_hint "There are still running $container_type containers:"
		echo "$container_list"
		read -rp "$(echo -e "${GREEN}" Do you want to stop them now? [y/N]: "${NC}")" choice
		case "$choice" in
		y | Y)
			log "Stopping $container_type containers ..."
			docker stop $container_list
			log "Kuscia $container_type containers stopped successfully!"
			;;
		n | N)
			log_error "Please manually stop them before uninstalling!"
			exit 1
			;;
		*)
			log_error "Invalid choice"
			exit 1
			;;
		esac
	fi

	return 0
}

function check_running_log_system_containers() {
	local log_system_containers=$(get_log_system_containers)
	local running_containers=""
	
	for container in $log_system_containers; do
		if docker ps --format '{{.Names}}' | grep -q "^${container}$"; then
			if [ -n "$running_containers" ]; then
				running_containers="${running_containers} ${container}"
			else
				running_containers="${container}"
			fi
		fi
	done

	if [ -n "$running_containers" ]; then
		log_hint "There are still running log-system containers:"
		echo "$running_containers"
		read -rp "$(echo -e "${GREEN}" Do you want to stop them now? [y/N]: "${NC}")" choice
		case "$choice" in
		y | Y)
			log "Stopping log-system containers ..."
			docker stop $running_containers
			log "Log-system containers stopped successfully!"
			;;
		n | N)
			log_error "Please manually stop them before uninstalling!"
			exit 1
			;;
		*)
			log_error "Invalid choice"
			exit 1
			;;
		esac
	fi

	return 0
}

function check_mysql_usage() {
	local mysql_container="$MYSQL_PREFIX"
	
	# 检查是否有其他log-system容器仍在使用MySQL
	local running_log_systems=$(docker ps --format '{{.Names}}' | grep "^${LOG_SYSTEM_PREFIX}" | wc -l)
	local all_log_systems=$(docker ps -a --format '{{.Names}}' | grep "^${LOG_SYSTEM_PREFIX}" | wc -l)
	
	if [ "$all_log_systems" -gt 1 ]; then
		log_hint "Warning: There are $all_log_systems log-system instances using the shared MySQL container."
		log_hint "Removing MySQL will affect all log-system instances!"
		read -rp "$(echo -e "${GREEN}" Do you really want to remove the shared MySQL container? [y/N]: "${NC}")" choice
		case "$choice" in
		y | Y)
			return 0  # 允许删除
			;;
		*)
			return 1  # 不删除MySQL
			;;
		esac
	fi
	
	return 0  # 只有一个实例或没有实例时可以删除
}

function remove_containers() {
	local container_type=$1

	check_running_containers "$container_type"

	container_list=$(get_all_container_list "$container_type")

	if [ -z "$container_list" ]; then
		case "$container_type" in
		"p2p")
			log_hint "No Kuscia p2p containers found!"
			;;
		"center")
			log_hint "No Kuscia center containers found!"
			;;
		"all")
			log_hint "No Kuscia containers found!"
			;;
		esac
	else
		log "Removing $container_type containers ..."
		docker rm $container_list
		log "Kuscia $container_type containers removed successfully!"
	fi

	return 0
}

function remove_log_system_containers() {
	check_running_log_system_containers

	local log_system_containers=$(get_log_system_containers)
	local mysql_container="$MYSQL_PREFIX"
	local non_mysql_containers=""
	
	# 分离MySQL容器和其他log-system容器
	for container in $log_system_containers; do
		if [ "$container" != "$mysql_container" ]; then
			if [ -n "$non_mysql_containers" ]; then
				non_mysql_containers="${non_mysql_containers} ${container}"
			else
				non_mysql_containers="${container}"
			fi
		fi
	done

	# 先删除非MySQL容器
	if [ -n "$non_mysql_containers" ]; then
		log "Removing log-system containers (excluding MySQL): $non_mysql_containers"
		docker rm $non_mysql_containers
		log "Log-system containers removed successfully!"
	else
		log_hint "No log-system containers found (excluding MySQL)!"
	fi
	
	# 检查是否应该删除MySQL容器
	if echo "$log_system_containers" | grep -q "$mysql_container"; then
		if check_mysql_usage; then
			log "Removing shared MySQL container: $mysql_container"
			docker rm "$mysql_container"
			log "Shared MySQL container removed successfully!"
		else
			log_hint "Shared MySQL container preserved (still used by other instances)"
		fi
	fi

	return 0
}

function remove_volumes() {
	local volume_type=$1

	volume_list=$(get_volume_list "$volume_type")

	if [ -z "$volume_list" ]; then
		case "$volume_type" in
		"p2p")
			log_hint "No Kuscia p2p volumes found!"
			;;
		"center")
			log_hint "No Kuscia center volumes found!"
			;;
		"all")
			log_hint "No Kuscia volumes found!"
			;;
		esac
	else
		log "Removing $volume_type volumes ..."
		docker volume rm $volume_list
		log "Kuscia $volume_type volumes removed successfully!"
	fi

	return 0
}

function remove_network() {

	if [ -z "$(docker network ls --format '{{.Name}}' -f name=${NETWORK_NAME})" ]; then
		log_hint "No Kuscia $NETWORK_NAME network found!"
		return 0
	fi

	CONTAINERS_USING_NETWORK=$(docker ps -a --filter "network=${NETWORK_NAME}" --format "{{.Names}}")

	if [ -n "$CONTAINERS_USING_NETWORK" ]; then
		log_hint "There are containers still using the $NETWORK_NAME network:"
		echo "$CONTAINERS_USING_NETWORK"
		log_hint "Please remove them before removing the $NETWORK_NAME network!"
		return 1
	fi

	log "Removing $NETWORK_NAME network ..."
	if ! docker network rm $NETWORK_NAME; then
		log_hint "Kuscia $NETWORK_NAME network removed failed!"
		return 1
	else
		log "Kuscia $NETWORK_NAME network removed successfully!"
	fi

	return 0
}

function uninstall() {
	local network_mode=$1

	remove_containers "$network_mode"
	remove_volumes "$network_mode"
	remove_network
}

if [ $# -eq 0 ]; then
	uninstall "all"
elif [ "$1" == "-h" ]; then
	print_usage
	exit 0
else
	case "$1" in
	"p2p")
		uninstall "p2p"
		;;
	"center")
		uninstall "center"
		;;
	"all")
		uninstall "all"
		;;
	*)
		log_error "Invalid network mode: $1"
		print_usage
		exit 1
		;;
	esac
fi
