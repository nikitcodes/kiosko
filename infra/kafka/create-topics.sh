#!/bin/sh
# =====================================================================================
# CREA LOS TÓPICOS DE KAFKA (lo ejecuta el contenedor "kafka-init" una vez y termina)
# =====================================================================================
# Desactivamos la auto-creación en el broker: así un error de tipeo en un nombre de tópico
# falla de forma visible en vez de crear un tópico fantasma en silencio.
#   --partitions 3 : hasta 3 consumidores del mismo grupo pueden leer en paralelo.
#   *.DLT          : "Dead Letter Topic", donde terminan los mensajes que fallaron tras reintentos.
# =====================================================================================
set -eu
BOOTSTRAP="kafka:19092"
TOPICS="order.created stock.reserved stock.rejected payment.completed payment.failed order.confirmed order.cancelled"

for topic in $TOPICS; do
  for name in "$topic" "$topic.DLT"; do
    /opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --create --if-not-exists \
      --topic "$name" --partitions 3 --replication-factor 1
  done
done

echo ">> Tópicos existentes:"
/opt/kafka/bin/kafka-topics.sh --bootstrap-server "$BOOTSTRAP" --list
