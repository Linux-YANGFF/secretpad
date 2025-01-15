#!/bin/bash

# Get the current directory of the script
PAD_DIR="$(cd "$(dirname "$(readlink -f "${BASH_SOURCE[0]}")")" && pwd)"

# Check if the script is run as root
check_root() {
    if [ "$EUID" -ne 0 ]; then
        echo "Please run this script as root."
        exit 1
    fi
}

# Update the system
update_system() {
    echo "Updating the system..."
    dnf update -y
}

# Install MySQL
install_mysql() {
    if command -v mysql &>/dev/null; then
        echo "MySQL is already installed. Skipping installation."
        echo -n "Enter the MySQL root user password (for the existing installation): "
        read -s MYSQL_ROOT_PASSWORD
    else
        echo "Installing MySQL..."
        dnf install -y @mysql
        systemctl start mysqld
        systemctl enable mysqld

        # Set MySQL root user password
        echo -n "Set the MySQL root user password: "
        read -s MYSQL_ROOT_PASSWORD
        echo
        mysqladmin --user=root password "$MYSQL_ROOT_PASSWORD"

        echo "MySQL installation and configuration completed."
    fi

    # Configure MySQL client
    configure_mysql_client
}

# Configure MySQL client
configure_mysql_client() {
    echo "Saving MySQL credentials to ~/.my.cnf..."
    cat <<EOF >~/.my.cnf
[client]
user=root
password=$MYSQL_ROOT_PASSWORD
EOF
    chmod 600 ~/.my.cnf
    echo "MySQL configuration updated in ~/.my.cnf."
}

# Check service status
check_service_status() {
    echo "Checking service statuses..."
    if systemctl is-active --quiet mysqld; then
        echo "MySQL service is running successfully."
    else
        echo "MySQL service is not running. Please check the logs."
    fi
}

# Main function
main() {
    check_root
    update_system
    install_mysql
    check_service_status

    echo "All components have been successfully installed:"
    echo "- MySQL installation completed (skipped if already installed), credentials saved in ~/.my.cnf."
}

main
