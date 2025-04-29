# Top-level Makefile for third-service

# Define subdirectories for the services (excluding 'common')
SUBDIRS := $(filter-out common/, $(wildcard */))

# Default target
all: $(SUBDIRS)

# Phony targets for each subdirectory
$(SUBDIRS):
	@echo "Building $@..."
	$(MAKE) -C $@

# Clean target to remove compiled files in each subdirectory
.PHONY: clean
clean:
	@echo "Cleaning all subdirectories..."
	for dir in $(SUBDIRS); do \
	    $(MAKE) -C $$dir clean; \
	done

# Add a help target for usability
.PHONY: help
help:
	@echo "Usage: make [target]"
	@echo "Targets:"
	@echo "  all      - Build all subdirectories"
	@echo "  clean    - Clean all subdirectories"
	@echo "  help     - Display this help message"
