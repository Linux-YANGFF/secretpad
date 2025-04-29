package util

import (
	"fmt"
	"bytes"
	"crypto/aes"
	"crypto/cipher"
	"encoding/base64"
	"errors"
)

// Encrypt 加密字符串
func Encrypt(key, plaintext string) (string, error) {
	if len(key) < aes.BlockSize {
		return "", errors.New("key length must be at least 16 bytes")
	}

	block, err := aes.NewCipher([]byte(key))
	if err != nil {
		return "", err
	}

	plaintextBytes := []byte(plaintext)
	blockSize := block.BlockSize()
	padding := blockSize - len(plaintextBytes)%blockSize
	paddedText := append(plaintextBytes, bytes.Repeat([]byte{byte(padding)}, padding)...)

	ciphertext := make([]byte, len(paddedText))
	mode := cipher.NewCBCEncrypter(block, []byte(key)[:blockSize])
	mode.CryptBlocks(ciphertext, paddedText)

	return base64.StdEncoding.EncodeToString(ciphertext), nil
}

// Decrypt 解密字符串
func Decrypt(key, ciphertext string) (string, error) {
	block, err := aes.NewCipher([]byte(key))
	if err != nil {
		return "", fmt.Errorf("invalid encryption key: %w", err)
	}

	blockSize := block.BlockSize()
	decoded, err := base64.StdEncoding.DecodeString(ciphertext)
	if err != nil {
		return "", fmt.Errorf("failed to decode ciphertext: %w", err)
	}

	if len(decoded)%blockSize != 0 {
		return "", fmt.Errorf("ciphertext length is not a multiple of the block size")
	}

	plaintext := make([]byte, len(decoded))
	mode := cipher.NewCBCDecrypter(block, []byte(key)[:blockSize])
	mode.CryptBlocks(plaintext, decoded)

	paddingLength := int(plaintext[len(plaintext)-1])
	if paddingLength > len(plaintext) {
		return "", fmt.Errorf("invalid padding length")
	}

	return string(plaintext[:len(plaintext)-paddingLength]), nil
}
