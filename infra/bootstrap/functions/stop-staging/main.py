"""Останавливает staging-VM, когда расход достиг бюджета.

Billing шлёт сообщения в Pub/Sub несколько раз в сутки при любом бюджете.
Функция реагирует только когда costAmount >= budgetAmount.
"""

import base64
import json
import os

import functions_framework
from google.api_core.exceptions import NotFound
from google.cloud import compute_v1

PROJECT = os.environ["TARGET_PROJECT"]
ZONE = os.environ["TARGET_ZONE"]
INSTANCE = os.environ["TARGET_INSTANCE"]


@functions_framework.cloud_event
def stop_staging(cloud_event):
    payload = json.loads(base64.b64decode(cloud_event.data["message"]["data"]))
    cost = float(payload.get("costAmount", 0))
    budget = float(payload.get("budgetAmount", 0))
    name = payload.get("budgetDisplayName", "?")

    if budget <= 0 or cost < budget:
        print(f"budget {name}: {cost:.2f}/{budget:.2f} USD, nothing to do")
        return

    client = compute_v1.InstancesClient()
    try:
        instance = client.get(project=PROJECT, zone=ZONE, instance=INSTANCE)
    except NotFound:
        print(f"{INSTANCE} not found in {PROJECT}/{ZONE}")
        return

    if instance.status != "RUNNING":
        print(f"{INSTANCE} is {instance.status}, skip")
        return

    client.stop(project=PROJECT, zone=ZONE, instance=INSTANCE)
    print(f"budget {name} exhausted ({cost:.2f}/{budget:.2f} USD): stopping {INSTANCE}")
