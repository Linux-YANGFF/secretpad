package utils

import (
	"fmt"
	"io/ioutil"
	"os"
	"path/filepath"
)

// ReadFile 读取文件内容，支持相对路径和绝对路径
// 如果是相对路径，会尝试从当前工作目录和项目根目录读取
func ReadFile(path string) (string, error) {
	// 尝试直接读取（绝对路径或当前目录的相对路径）
	content, err := os.ReadFile(path)
	if err == nil {
		return string(content), nil
	}

	// 获取当前工作目录
	cwd, err := os.Getwd()
	if err != nil {
		return "", fmt.Errorf("无法获取当前工作目录: %w", err)
	}

	// 尝试从当前工作目录读取
	cwdPath := filepath.Join(cwd, path)
	content, err = os.ReadFile(cwdPath)
	if err == nil {
		return string(content), nil
	}

	// 尝试从HOME目录读取
	homePath := filepath.Join(os.Getenv("HOME"), "code/secretpad", path)
	content, err = os.ReadFile(homePath)
	if err == nil {
		return string(content), nil
	}

	// 尝试从根目录开始的完整路径读取
	rootPath := filepath.Join("/", path)
	content, err = os.ReadFile(rootPath)
	if err == nil {
		return string(content), nil
	}

	// 尝试从备用位置读取
	altPath := "/etc/log-system/db/migration/" + filepath.Base(path)
	content, err = os.ReadFile(altPath)
	if err == nil {
		return string(content), nil
	}

	// 所有尝试都失败，返回最初的错误
	return "", fmt.Errorf("文件不存在: %s", path)
}

// WriteFile 写入文件内容，如果文件不存在则创建它
func WriteFile(filePath string, content string) error {
	// 确保目录存在
	dir := filepath.Dir(filePath)
	if err := os.MkdirAll(dir, 0755); err != nil {
		return fmt.Errorf("创建目录 %s 失败: %w", dir, err)
	}

	// 写入文件
	err := ioutil.WriteFile(filePath, []byte(content), 0644)
	if err != nil {
		return fmt.Errorf("写入文件 %s 失败: %w", filePath, err)
	}

	return nil
}

// FileExists 检查文件是否存在
func FileExists(filePath string) bool {
	info, err := os.Stat(filePath)
	if err != nil {
		return false
	}
	return !info.IsDir()
}

// DirExists 检查目录是否存在
func DirExists(dirPath string) bool {
	info, err := os.Stat(dirPath)
	if err != nil {
		return false
	}
	return info.IsDir()
}
