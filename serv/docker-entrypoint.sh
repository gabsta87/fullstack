#!/bin/sh
# Starts as root only to hand the media volumes to the application user (volumes created by older images
# belong to root; the check on the top directory keeps later starts instant), then drops root for good.
set -e
for dir in /var/serv-media /var/serv-private; do
  if [ "$(stat -c %u "$dir")" != "$(id -u venus)" ]; then
    chown -R venus:venus "$dir"
  fi
done
exec su-exec venus java -jar /app/app.jar "$@"
