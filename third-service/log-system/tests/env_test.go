package test

import "os"

func init() {
	os.Setenv("LOG_SYSTEM_DEFAULT_TENANT", "test-tenant")
}
