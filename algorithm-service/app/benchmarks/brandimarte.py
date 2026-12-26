"""Brandimarte (1993) MK01-MK10 FJSP benchmark loader & parser."""

from __future__ import annotations

import os
from typing import Any, Dict, List

DATA_DIR = os.path.join(os.path.dirname(__file__), "data")

# Published literature metadata & Best Known Solutions (BKS) for Brandimarte MK01-MK10
BRANDIMARTE_META: Dict[str, Dict[str, Any]] = {
    "MK01": {"jobs": 10, "machines": 6, "ops": 55, "bks_makespan": 40, "description": "经典小规模高柔性算例(10工件×6机台, 55工序)"},
    "MK02": {"jobs": 10, "machines": 6, "ops": 58, "bks_makespan": 26, "description": "极高柔性多选机台算例(10工件×6机台, 58工序)"},
    "MK03": {"jobs": 15, "machines": 8, "ops": 150, "bks_makespan": 204, "description": "中大规模长工艺链算例(15工件×8机台, 150工序)"},
    "MK04": {"jobs": 15, "machines": 8, "ops": 90, "bks_makespan": 60, "description": "中规模均衡柔性算例(15工件×8机台, 90工序)"},
    "MK05": {"jobs": 15, "machines": 4, "ops": 106, "bks_makespan": 172, "description": "少机台高瓶颈负荷算例(15工件×4机台, 106工序)"},
    "MK06": {"jobs": 10, "machines": 15, "ops": 150, "bks_makespan": 57, "description": "多机台长工艺柔性算例(10工件×15机台, 150工序)"},
    "MK07": {"jobs": 20, "machines": 5, "ops": 100, "bks_makespan": 139, "description": "多订单少机台拥挤算例(20工件×5机台, 100工序)"},
    "MK08": {"jobs": 20, "machines": 10, "ops": 225, "bks_makespan": 523, "description": "大规模复杂工序链算例(20工件×10机台, 225工序)"},
    "MK09": {"jobs": 20, "machines": 10, "ops": 240, "bks_makespan": 307, "description": "大规模高柔性算例(20工件×10机台, 240工序)"},
    "MK10": {"jobs": 20, "machines": 15, "ops": 240, "bks_makespan": 197, "description": "超大规模15机台综合算例(20工件×15机台, 240工序)"},
}


def parse_fjs_file(filepath: str, code: str) -> Dict[str, Any]:
    """Parse a standard Brandimarte .fjs file into structured machines, jobs, and orders."""
    with open(filepath, "r", encoding="utf-8") as f:
        raw_lines = [line.strip() for line in f if line.strip()]

    header_tokens = raw_lines[0].split()
    num_jobs = int(header_tokens[0])
    num_machines = int(header_tokens[1])
    machines = [f"M{i}" for i in range(1, num_machines + 1)]

    # Detect whether machine indices in the file are 0-based or 1-based
    all_machine_ids: List[int] = []
    parsed_raw_jobs = []
    for j_idx in range(1, num_jobs + 1):
        tokens = [int(x) for x in raw_lines[j_idx].split()]
        num_ops = tokens[0]
        pos = 1
        ops = []
        for o_idx in range(1, num_ops + 1):
            k = tokens[pos]
            pos += 1
            cands = []
            for _ in range(k):
                m_id = tokens[pos]
                p_time = tokens[pos + 1]
                pos += 2
                all_machine_ids.append(m_id)
                cands.append((m_id, float(p_time)))
            ops.append((o_idx, cands))
        parsed_raw_jobs.append((j_idx, ops))

    zero_based = (min(all_machine_ids) == 0)

    orders = []
    total_ops = 0
    for j_idx, ops in parsed_raw_jobs:
        total_ops += len(ops)
        job_code = f"{code}-J{j_idx:02d}"
        order_no = f"{code}-ORD-{j_idx:02d}"
        # Estimate reasonable synthetic due date = 1.35 * sum(avg_proc_time) + buffer
        est_work = 0.0
        op_dtos = []
        for o_idx, cands in ops:
            cand_list = []
            for m_id, p_time in cands:
                m_num = m_id + 1 if zero_based else m_id
                cand_list.append({"machine_code": f"M{m_num}", "proc_time": p_time})
            est_work += sum(c["proc_time"] for c in cand_list) / len(cand_list)
            op_dtos.append(
                {
                    "op_index": o_idx,
                    "op_code": f"{job_code}-O{o_idx:02d}",
                    "op_name": f"工件{j_idx}-工序{o_idx}",
                    "candidates": cand_list,
                }
            )

        bks = BRANDIMARTE_META.get(code, {}).get("bks_makespan", est_work * 1.5)
        due_date = round(max(est_work * 1.35, bks * 0.95), 1)
        priority = "URGENT" if j_idx % 4 == 1 else "NORMAL"
        priority_weight = 2.0 if priority == "URGENT" else 1.0

        orders.append(
            {
                "order_no": order_no,
                "job_code": job_code,
                "release_time": 0.0,
                "due_date": due_date,
                "priority": priority,
                "priority_weight": priority_weight,
                "operations": op_dtos,
            }
        )

    meta = BRANDIMARTE_META.get(code, {})
    return {
        "code": code,
        "num_jobs": num_jobs,
        "num_machines": num_machines,
        "num_operations": total_ops,
        "bks_makespan": meta.get("bks_makespan"),
        "description": meta.get("description", f"Brandimarte {code} 基准算例"),
        "machines": machines,
        "orders": orders,
    }


def list_benchmarks() -> List[Dict[str, Any]]:
    """Return metadata list for all available MK01-MK10 benchmarks."""
    items = []
    for i in range(1, 11):
        code = f"MK{i:02d}"
        fpath = os.path.join(DATA_DIR, f"mk{i:02d}.fjs")
        meta = BRANDIMARTE_META[code]
        items.append(
            {
                "code": code,
                "num_jobs": meta["jobs"],
                "num_machines": meta["machines"],
                "num_operations": meta["ops"],
                "bks_makespan": meta["bks_makespan"],
                "description": meta["description"],
                "available": os.path.exists(fpath),
            }
        )
    return items


def load_benchmark(code: str) -> Dict[str, Any]:
    """Load a specific Brandimarte benchmark instance by code (MK01..MK10)."""
    norm = code.strip().upper()
    if norm not in BRANDIMARTE_META:
        raise ValueError(f"Unsupported benchmark code: {code}. Expected MK01..MK10.")
    fpath = os.path.join(DATA_DIR, f"{norm.lower()}.fjs")
    if not os.path.exists(fpath):
        raise FileNotFoundError(f"Benchmark file not found: {fpath}")
    return parse_fjs_file(fpath, norm)
