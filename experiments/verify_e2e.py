"""End-to-End Full-Stack Integration Test for Python FastAPI + Java Spring Boot + Vue 3 Frontend."""

from __future__ import annotations

import copy
import subprocess
import sys
import time
from pathlib import Path

import requests

ROOT = Path(__file__).resolve().parent.parent


def main() -> None:
    procs = []
    try:
        p_py = subprocess.Popen(
            [sys.executable, "-m", "uvicorn", "app.main:app", "--host", "127.0.0.1", "--port", "8000"],
            cwd=str(ROOT / "algorithm-service"),
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        procs.append(p_py)

        p_java = subprocess.Popen(
            ["java", "-jar", str(ROOT / "backend" / "target" / "fjsp-scheduling-backend-1.0.0.jar"), "--spring.profiles.active=h2"],
            cwd=str(ROOT / "backend"),
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        procs.append(p_java)

        p_fe = subprocess.Popen(
            ["cmd", "/c", "npm run preview -- --host 127.0.0.1 --port 5173"],
            cwd=str(ROOT / "frontend"),
            stdout=subprocess.DEVNULL,
            stderr=subprocess.DEVNULL,
        )
        procs.append(p_fe)

        for i in range(45):
            try:
                r1 = requests.get("http://127.0.0.1:8000/health", timeout=2)
                r2 = requests.get("http://127.0.0.1:8080/api/health", timeout=2)
                r3 = requests.get("http://127.0.0.1:5173/", timeout=2)
                if r1.status_code == 200 and r2.status_code == 200 and r3.status_code == 200:
                    print(f"[BOOT] All 3 services ready in {i + 1}s")
                    break
            except Exception:
                pass
            time.sleep(1)
        else:
            raise RuntimeError("Services failed to boot within 45s")

        # 1. Health check
        h = requests.get("http://127.0.0.1:8080/api/health").json()
        assert h["code"] == 200 and h["data"]["backend"] == "UP" and h["data"]["algorithmService"]["status"] == "UP"
        print("[PASS] 1. Health check (Spring Boot + FastAPI UP)")

        # 2. JWT + RBAC checks
        assert requests.get("http://127.0.0.1:8080/api/orders").status_code == 401
        sup_tok = requests.post(
            "http://127.0.0.1:8080/api/auth/login",
            json={"username": "supervisor", "password": "super123"},
        ).json()["data"]["token"]
        r_forbid = requests.post(
            "http://127.0.0.1:8080/api/orders/generate",
            headers={"Authorization": f"Bearer {sup_tok}"},
            json={"count": 2},
        )
        assert r_forbid.status_code == 403

        adm_tok = requests.post(
            "http://127.0.0.1:8080/api/auth/login",
            json={"username": "admin", "password": "admin123"},
        ).json()["data"]["token"]
        users = requests.get(
            "http://127.0.0.1:8080/api/users",
            headers={"Authorization": f"Bearer {adm_tok}"},
        ).json()["data"]
        assert len(users) >= 3

        sch_tok = requests.post(
            "http://127.0.0.1:8080/api/auth/login",
            json={"username": "scheduler", "password": "sched123"},
        ).json()["data"]["token"]
        hdr = {"Authorization": f"Bearer {sch_tok}"}
        print("[PASS] 2. JWT + RBAC authentication & role authorization (401/403/200)")

        # 3. Dashboard & initial factory data
        ov = requests.get("http://127.0.0.1:8080/api/dashboard/overview", headers=hdr).json()["data"]
        assert ov["machineCount"] == 6 and ov["orderCount"] == 8
        print(f"[PASS] 3. Dashboard overview (machines={ov['machineCount']}, orders={ov['orderCount']})")

        # 4. Import Brandimarte MK01
        imp = requests.post("http://127.0.0.1:8080/api/benchmarks/MK01/import", headers=hdr).json()["data"]
        assert imp["machinesImported"] == 6 and imp["ordersImported"] == 10 and imp["operationsImported"] == 55
        print(f"[PASS] 4. Brandimarte MK01 one-click import (machines={imp['machinesImported']}, orders={imp['ordersImported']}, ops={imp['operationsImported']})")

        # 5. Static scheduling on DEFAULT (FCFS vs IGA) and MK01 (IGA)
        p_fcfs = requests.post(
            "http://127.0.0.1:8080/api/schedules/static",
            headers=hdr,
            json={"benchmarkTag": "DEFAULT", "algorithm": "FCFS"},
        ).json()["data"]
        p_iga = requests.post(
            "http://127.0.0.1:8080/api/schedules/static",
            headers=hdr,
            json={"benchmarkTag": "DEFAULT", "algorithm": "IGA", "gaParams": {"popSize": 40, "generations": 40, "seed": 42}},
        ).json()["data"]
        assert p_fcfs["validation"]["valid"] is True and p_iga["validation"]["valid"] is True
        assert p_iga["plan"]["makespan"] <= p_fcfs["plan"]["makespan"]

        p_mk1 = requests.post(
            "http://127.0.0.1:8080/api/schedules/static",
            headers=hdr,
            json={"benchmarkTag": "MK01", "algorithm": "IGA", "gaParams": {"popSize": 40, "generations": 40, "seed": 42}},
        ).json()["data"]
        assert p_mk1["validation"]["valid"] is True and len(p_mk1["tasks"]) == 55
        print(
            f"[PASS] 5. Static scheduling (DEFAULT FCFS={p_fcfs['plan']['makespan']}, IGA={p_iga['plan']['makespan']}; "
            f"MK01 IGA={p_mk1['plan']['makespan']})"
        )

        # 6. Interactive Gantt drag conflict detection + topological repair + save manual version
        plan_id = p_iga["plan"]["id"]
        edited = copy.deepcopy(p_iga["tasks"])
        # Inject an explicit machine overlap & precedence violation
        edited[3]["startTime"] = 0.0
        edited[3]["endTime"] = edited[3]["procTime"]
        val_res = requests.post(
            f"http://127.0.0.1:8080/api/schedules/{plan_id}/validate",
            headers=hdr,
            json={"tasks": edited},
        ).json()["data"]
        assert val_res["valid"] is False and val_res["conflict_count"] >= 1

        rep_res = requests.post(
            f"http://127.0.0.1:8080/api/schedules/{plan_id}/repair",
            headers=hdr,
            json={"tasks": edited},
        ).json()["data"]
        assert rep_res["validation"]["valid"] is True and rep_res["shiftedCount"] >= 1

        man_res = requests.post(
            f"http://127.0.0.1:8080/api/schedules/{plan_id}/save-manual",
            headers=hdr,
            json={"planName": "人工微调测试版", "tasks": rep_res["repairedTasks"]},
        ).json()["data"]
        assert man_res["plan"]["planType"] == "MANUAL_EDIT"
        print(
            f"[PASS] 6. Interactive Gantt validate(conflicts={val_res['conflict_count']}) -> "
            f"repair(valid=True, shifted={rep_res['shiftedCount']}) -> save-manual(planId={man_res['plan']['id']})"
        )

        # 7. Dynamic rescheduling all 3 disturbance types
        mk1_id = p_mk1["plan"]["id"]
        res_f = requests.post(
            "http://127.0.0.1:8080/api/disturbances/reschedule",
            headers=hdr,
            json={
                "sourcePlanId": mk1_id,
                "eventType": "MACHINE_FAULT",
                "triggerTime": 12.0,
                "faultMachineCode": "M2",
                "faultDuration": 10.0,
                "compareGlobal": True,
            },
        ).json()["data"]
        assert res_f["localValidation"]["valid"] and res_f["globalValidation"]["valid"]
        assert res_f["localPlan"]["plan"]["disruptionRate"] < res_f["globalPlan"]["plan"]["disruptionRate"]

        res_u = requests.post(
            "http://127.0.0.1:8080/api/disturbances/reschedule",
            headers=hdr,
            json={
                "sourcePlanId": mk1_id,
                "eventType": "URGENT_ORDER",
                "triggerTime": 12.0,
                "compareGlobal": True,
            },
        ).json()["data"]
        assert res_u["localValidation"]["valid"] and res_u["globalValidation"]["valid"]

        t_ot = next(t for t in p_mk1["tasks"] if t["startTime"] >= 12.0)
        res_o = requests.post(
            "http://127.0.0.1:8080/api/disturbances/reschedule",
            headers=hdr,
            json={
                "sourcePlanId": mk1_id,
                "eventType": "OP_OVERTIME",
                "triggerTime": 12.0,
                "targetOrderNo": t_ot["orderNo"],
                "targetOpIndex": t_ot["opIndex"],
                "extraProcTime": 6.0,
                "compareGlobal": True,
            },
        ).json()["data"]
        assert res_o["localValidation"]["valid"] and res_o["globalValidation"]["valid"]
        print(
            f"[PASS] 7. Dynamic rescheduling x3 ("
            f"FAULT local={res_f['localPlan']['plan']['disruptionRate']}% vs global={res_f['globalPlan']['plan']['disruptionRate']}%; "
            f"URGENT local={res_u['localPlan']['plan']['disruptionRate']}% vs global={res_u['globalPlan']['plan']['disruptionRate']}%; "
            f"OVERTIME local={res_o['localPlan']['plan']['disruptionRate']}% vs global={res_o['globalPlan']['plan']['disruptionRate']}%)"
        )

        # 8. Audit logs & Frontend Vite preview check
        logs = requests.get(
            "http://127.0.0.1:8080/api/audit-logs",
            headers={"Authorization": f"Bearer {adm_tok}"},
        ).json()["data"]
        assert len(logs) >= 5

        fe_html = requests.get("http://127.0.0.1:5173/").text
        assert 'id="app"' in fe_html and "FJSP-APS" in fe_html
        print(f"[PASS] 8. Audit logs ({len(logs)} entries) & Frontend Vite preview HTML verified")
        print("=== ALL END-TO-END FULL-STACK CHECKS PASSED 100% ===")
    finally:
        for p in procs:
            try:
                subprocess.run(["taskkill", "/F", "/T", "/PID", str(p.pid)], stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            except Exception:
                pass


if __name__ == "__main__":
    main()
