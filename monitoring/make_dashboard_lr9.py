#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
Генератор Dashboard Grafana для лабораторной работы № 9 (вариант 7 «Отель»).

Скрипт создаёт JSON-файл Dashboard с панелями показателей надёжности:

    * общее количество операций;
    * количество успешных операций;
    * количество неуспешных операций;
    * количество ошибок, обнаруженных приложением;
    * количество неудачных отправок уведомлений (отказ зависимости).

Запуск:
    python D:\\bbgg\\hotel\\monitoring\\make_dashboard_lr9.py

Результат:
    D:\\bbgg\\hotel\\monitoring\\grafana\\hotel-lr9-dashboard.json
"""

import json
import os

BASE_DIR = os.path.dirname(os.path.abspath(__file__))
OUT_FILE = os.path.join(BASE_DIR, "grafana", "hotel-lr9-dashboard.json")

DATASOURCE = {"type": "prometheus", "uid": "prometheus"}

DASHBOARD = {
    "annotations": {"list": []},
    "description": "Показатели надёжности приложения «Отель» (ЛР №9): операции, успехи, ошибки",
    "editable": True,
    "graphTooltip": 1,
    "id": None,
    "links": [],
    "panels": [],
    "refresh": "5s",
    "schemaVersion": 39,
    "tags": ["hotel", "reliability", "lr9"],
    "templating": {"list": []},
    "time": {"from": "now-15m", "to": "now"},
    "timepicker": {},
    "timezone": "browser",
    "title": "Hotel Reliability Monitoring (ЛР №9)",
    "uid": "hotel-lr9",
    "version": 1,
    "weekStart": "",
}


def field_defaults(unit="short", palette=False):
    """Значения по умолчанию для панели."""
    defaults = {
        "color": {"mode": "palette-classic" if palette else "thresholds"},
        "mappings": [],
        "thresholds": {
            "mode": "absolute",
            "steps": [{"color": "green", "value": None}],
        },
        "unit": unit,
    }
    if palette:
        defaults["custom"] = {
            "axisPlacement": "auto",
            "drawStyle": "line",
            "fillOpacity": 10,
            "lineInterpolation": "linear",
            "lineWidth": 1,
            "pointSize": 5,
            "showPoints": "never",
            "spanNulls": False,
            "stacking": {"group": "A", "mode": "none"},
        }
    return defaults


def stat_panel(panel_id, title, expr, grid_pos, legend="__auto", unit="short",
               description=""):
    """Панель типа stat: одно значение."""
    return {
        "datasource": DATASOURCE,
        "description": description,
        "fieldConfig": {"defaults": field_defaults(unit=unit), "overrides": []},
        "gridPos": grid_pos,
        "id": panel_id,
        "options": {
            "colorMode": "value",
            "graphMode": "area",
            "justifyMode": "auto",
            "orientation": "auto",
            "reduceOptions": {
                "calcs": ["lastNotNull"],
                "fields": "",
                "values": False,
            },
            "textMode": "auto",
        },
        "targets": [{"expr": expr, "legendFormat": legend, "refId": "A"}],
        "title": title,
        "type": "stat",
    }


def timeseries_panel(panel_id, title, targets, grid_pos, description=""):
    """Панель типа timeseries: несколько рядов."""
    return {
        "datasource": DATASOURCE,
        "description": description,
        "fieldConfig": {"defaults": field_defaults(palette=True), "overrides": []},
        "gridPos": grid_pos,
        "id": panel_id,
        "options": {
            "legend": {
                "calcs": [],
                "displayMode": "list",
                "placement": "bottom",
                "showLegend": True,
            },
            "tooltip": {"mode": "multi", "sort": "none"},
        },
        "targets": [
            {"expr": expr, "legendFormat": legend, "refId": chr(ord("A") + index)}
            for index, (expr, legend) in enumerate(targets)
        ],
        "title": title,
        "type": "timeseries",
    }


DASHBOARD["panels"] = [
    stat_panel(
        1, "Всего операций", "sum(application_operations_total)",
        {"h": 6, "w": 6, "x": 0, "y": 0},
        description="Общее количество выполненных операций: сумма по метке result.",
    ),
    stat_panel(
        2, "Успешных операций", 'application_operations_total{result="success"}',
        {"h": 6, "w": 6, "x": 6, "y": 0},
        description="Операции, завершившиеся корректно.",
    ),
    stat_panel(
        3, "Неуспешных операций", 'application_operations_total{result="error"}',
        {"h": 6, "w": 6, "x": 12, "y": 0},
        description="Операции, отклонённые по правилам или завершившиеся ошибкой.",
    ),
    stat_panel(
        4, "Ошибок приложения", "application_errors_total",
        {"h": 6, "w": 6, "x": 18, "y": 0},
        description="Количество ошибок, обнаруженных приложением.",
    ),
    stat_panel(
        5, "Неудачных уведомлений", "hotel_notifications_failure_total",
        {"h": 6, "w": 6, "x": 0, "y": 6},
        description="Отказ дополнительной зависимости (службы уведомлений).",
    ),
    stat_panel(
        6, "Броней номеров", "hotel_bookings_total",
        {"h": 6, "w": 6, "x": 6, "y": 6},
        description="Успешно созданные брони (вариант 7 «Отель»).",
    ),
    stat_panel(
        7, "Доля ошибочных операций",
        'sum(application_operations_total{result="error"}) / sum(application_operations_total)',
        {"h": 6, "w": 6, "x": 12, "y": 6},
        unit="percentunit",
        description="Отношение неуспешных операций к общему числу операций.",
    ),
    stat_panel(
        8, "Средняя длительность операции",
        "rate(application_operations_duration_seconds_sum[1m]) / rate(application_operations_duration_seconds_count[1m])",
        {"h": 6, "w": 6, "x": 18, "y": 6},
        unit="s",
        description="Среднее время выполнения операции бронирования.",
    ),
    timeseries_panel(
        9, "Операции по времени (increase)",
        [
            ("increase(application_operations_total[1m])", "все операции"),
            ('increase(application_operations_total{result="success"}[1m])', "успешные"),
            ('increase(application_operations_total{result="error"}[1m])', "неуспешные"),
        ],
        {"h": 8, "w": 12, "x": 0, "y": 12},
        description="Количество операций за минуту по метке результата.",
    ),
    timeseries_panel(
        10, "Ошибки бронирования по причинам",
        [
            ("increase(hotel_bookings_conflict_total[1m])", "занятый номер"),
            ("increase(hotel_bookings_error_total[1m])", "нарушение правил"),
            ("increase(application_errors_total[1m])", "все ошибки"),
        ],
        {"h": 8, "w": 12, "x": 12, "y": 12},
        description="Отказы по отдельным причинам: конфликт дат и нарушение правил окружения.",
    ),
    timeseries_panel(
        11, "Отказ зависимости (уведомления)",
        [
            ("increase(hotel_notifications_failure_total[1m])", "неудачные уведомления"),
            ("increase(hotel_notifications_total[1m])", "успешные уведомления"),
        ],
        {"h": 8, "w": 12, "x": 0, "y": 20},
        description="Моделирование отказа службы уведомлений: основная операция не отменяется.",
    ),
    timeseries_panel(
        12, "Бронирования по типу номера",
        [("hotel_bookings_by_room_type_total", "{{room_type}}")],
        {"h": 8, "w": 12, "x": 12, "y": 20},
        description="Распределение броней по категориям номеров.",
    ),
]


def main():
    os.makedirs(os.path.dirname(OUT_FILE), exist_ok=True)
    with open(OUT_FILE, "w", encoding="utf-8") as file:
        json.dump(DASHBOARD, file, ensure_ascii=False, indent=2)
    print("Dashboard создан: %s" % OUT_FILE)
    print("Панелей: %d" % len(DASHBOARD["panels"]))


if __name__ == "__main__":
    main()
