#!/bin/sh
set -eu
if [ "${RENEWED_LINEAGE:-}" = /etc/letsencrypt/live/api.chengxinjian.com ]; then
    docker compose --env-file /etc/cxj-client-trial/service.env \
        -f /opt/cxj-client-trial/compose.yml exec -T gateway nginx -s reload
fi
