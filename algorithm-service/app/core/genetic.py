"""
Standard Genetic Algorithm (SGA) and Self-Developed Improved Genetic Algorithm (IGA)
for Flexible Job Shop Scheduling Problem (FJSP).

100% custom implementation using dual-layer OS+MS encoding:
- SGA: random initialization + fixed crossover/mutation rates.
- IGA: 60% heuristic hybrid initialization (30% Global Min-Load + 30% Local Min-Load/EDD)
       + 40% random initialization, adaptive Pc/Pm by fitness, POX + uniform MS crossover,
       guided neighborhood mutation, Top-K elitism, and lightweight bottleneck local search.
"""

from __future__ import annotations

import random
import time
from typing import Dict, List, Optional, Tuple

from app.core.decoder import (
    ProblemInstance,
    decode_chromosome,
    evaluate_decoded,
)
from app.core.heuristics import solve_fcfs, solve_spt
from app.models.schemas import ConvergencePoint, GAParams, ObjectiveWeights, ScheduleMetrics

Chromosome = Tuple[List[int], List[int]]  # (os_seq, ms_sel)


def _unlocked_os_template(problem: ProblemInstance) -> List[int]:
    """Return base OS multiset containing one job_idx per unlocked operation."""
    template: List[int] = []
    for j_idx, g_list in enumerate(problem.job_ops):
        for g_idx in g_list:
            if g_idx not in problem.locked_ops:
                template.append(j_idx)
    return template


def calibrate_normalization_scales(
    problem: ProblemInstance,
    weights: ObjectiveWeights,
    min_start_floor: float = 0.0,
) -> None:
    """Calibrate (C_ref, T_ref, L_ref, S_ref) from fast heuristic baselines for balanced multi-objective fitness."""
    _, m_fcfs, _ = solve_fcfs(problem, weights, min_start_floor=min_start_floor)
    _, m_spt, _ = solve_spt(problem, weights, min_start_floor=min_start_floor)

    c_ref = max(min(m_fcfs.makespan, m_spt.makespan), 1.0)
    t_ref = max(max(m_fcfs.total_tardiness, m_spt.total_tardiness), c_ref * 0.5, 1.0)
    l_ref = max(max(m_fcfs.load_std_dev, m_spt.load_std_dev), c_ref * 0.25, 1.0)
    problem.norm_scales = (c_ref, t_ref, l_ref, 1.0)


def _random_chromosome(problem: ProblemInstance, os_template: List[int], rng: random.Random) -> Chromosome:
    os_seq = list(os_template)
    rng.shuffle(os_seq)
    ms_sel = [rng.randrange(len(op.candidates)) for op in problem.ops]
    return os_seq, ms_sel


def _global_load_balanced_chromosome(
    problem: ProblemInstance,
    os_template: List[int],
    rng: random.Random,
) -> Chromosome:
    """Global minimum load balancing (GLB) initialization for MS + MWR/EDD-biased OS."""
    num_m = len(problem.machines)
    machine_loads = [0.0] * num_m
    for g_idx, (m_idx, st, et) in problem.locked_ops.items():
        machine_loads[m_idx] += (et - st)

    ms_sel = [0] * len(problem.ops)
    job_indices = list(range(len(problem.orders)))
    rng.shuffle(job_indices)

    for j_idx in job_indices:
        for g_idx in problem.job_ops[j_idx]:
            op = problem.ops[g_idx]
            if g_idx in problem.locked_ops:
                locked_m = problem.locked_ops[g_idx][0]
                for c_idx, (m_idx, _) in enumerate(op.candidates):
                    if m_idx == locked_m:
                        ms_sel[g_idx] = c_idx
                        break
                continue
            best_c = 0
            best_load = float("inf")
            for c_idx, (m_idx, pt) in enumerate(op.candidates):
                cand_load = machine_loads[m_idx] + pt
                if cand_load < best_load or (abs(cand_load - best_load) < 1e-6 and rng.random() < 0.5):
                    best_load = cand_load
                    best_c = c_idx
            ms_sel[g_idx] = best_c
            chosen_m, chosen_pt = op.candidates[best_c]
            machine_loads[chosen_m] += chosen_pt

    # Build OS biased by remaining work & urgency
    os_seq = _heuristic_os(problem, ms_sel, rng, mode="MWR")
    if len(os_seq) != len(os_template):
        os_seq = list(os_template)
        rng.shuffle(os_seq)
    return os_seq, ms_sel


def _local_load_balanced_chromosome(
    problem: ProblemInstance,
    os_template: List[int],
    rng: random.Random,
) -> Chromosome:
    """Local minimum load / shortest-time initialization (LLB) for MS + EDD-biased OS."""
    num_m = len(problem.machines)
    ms_sel = [0] * len(problem.ops)

    for j_idx, g_list in enumerate(problem.job_ops):
        local_loads = [0.0] * num_m
        for g_idx in g_list:
            op = problem.ops[g_idx]
            best_c = 0
            best_score = float("inf")
            for c_idx, (m_idx, pt) in enumerate(op.candidates):
                # Prefer shorter processing time while avoiding local self-contention
                score = local_loads[m_idx] * 0.5 + pt
                if score < best_score or (abs(score - best_score) < 1e-6 and rng.random() < 0.5):
                    best_score = score
                    best_c = c_idx
            ms_sel[g_idx] = best_c
            chosen_m, chosen_pt = op.candidates[best_c]
            local_loads[chosen_m] += chosen_pt

    os_seq = _heuristic_os(problem, ms_sel, rng, mode="EDD")
    if len(os_seq) != len(os_template):
        os_seq = list(os_template)
        rng.shuffle(os_seq)
    return os_seq, ms_sel


def _heuristic_os(
    problem: ProblemInstance,
    ms_sel: List[int],
    rng: random.Random,
    mode: str = "MWR",
) -> List[int]:
    """Generate an OS sequence using randomized Most-Work-Remaining (MWR) or Earliest-Due-Date (EDD)."""
    rem_ops: Dict[int, List[int]] = {}
    rem_work: Dict[int, float] = {}
    for j_idx, g_list in enumerate(problem.job_ops):
        unlocked = [g for g in g_list if g not in problem.locked_ops]
        if unlocked:
            rem_ops[j_idx] = unlocked
            rem_work[j_idx] = sum(problem.ops[g].candidates[ms_sel[g] % len(problem.ops[g].candidates)][1] for g in unlocked)

    os_seq: List[int] = []
    while rem_ops:
        active = list(rem_ops.keys())
        if len(active) == 1:
            chosen = active[0]
        elif rng.random() < 0.75:
            if mode == "MWR":
                # Pick among top-2 most work remaining for slight diversity
                active.sort(key=lambda j: (-rem_work[j], problem.orders[j].due_date))
                chosen = active[0] if rng.random() < 0.7 else active[min(1, len(active) - 1)]
            else:
                # EDD + priority weight
                active.sort(key=lambda j: (problem.orders[j].due_date / max(problem.orders[j].priority_weight, 0.5), -rem_work[j]))
                chosen = active[0] if rng.random() < 0.7 else active[min(1, len(active) - 1)]
        else:
            chosen = rng.choice(active)

        g_idx = rem_ops[chosen].pop(0)
        os_seq.append(chosen)
        op = problem.ops[g_idx]
        pt = op.candidates[ms_sel[g_idx] % len(op.candidates)][1]
        rem_work[chosen] -= pt
        if not rem_ops[chosen]:
            del rem_ops[chosen]

    return os_seq


def _pox_crossover(os1: List[int], os2: List[int], num_jobs: int, rng: random.Random) -> Tuple[List[int], List[int]]:
    """Precedence Operation Crossover (POX) preserving exact job occurrence counts."""
    n = len(os1)
    if n <= 1 or num_jobs <= 1:
        return list(os1), list(os2)

    # Split jobs into two non-empty random subsets J1 and J2
    all_jobs = list(range(num_jobs))
    k = rng.randint(1, max(1, num_jobs - 1))
    j1 = set(rng.sample(all_jobs, k))

    def build_child(p_a: List[int], p_b: List[int]) -> List[int]:
        child = [-1] * n
        for idx, job in enumerate(p_a):
            if job in j1:
                child[idx] = job
        fill_iter = (job for job in p_b if job not in j1)
        for idx in range(n):
            if child[idx] == -1:
                child[idx] = next(fill_iter)
        return child

    return build_child(os1, os2), build_child(os2, os1)


def _uniform_ms_crossover(ms1: List[int], ms2: List[int], rng: random.Random) -> Tuple[List[int], List[int]]:
    """Uniform crossover on machine assignment vector."""
    n = len(ms1)
    c1 = list(ms1)
    c2 = list(ms2)
    for i in range(n):
        if rng.random() < 0.5:
            c1[i], c2[i] = c2[i], c1[i]
    return c1, c2


def _mutate_sga(chrom: Chromosome, problem: ProblemInstance, pm: float, rng: random.Random) -> Chromosome:
    """Standard random swap OS mutation + random MS machine mutation."""
    os_seq = list(chrom[0])
    ms_sel = list(chrom[1])
    n_os = len(os_seq)
    if n_os >= 2 and rng.random() < pm:
        i, j = rng.sample(range(n_os), 2)
        os_seq[i], os_seq[j] = os_seq[j], os_seq[i]

    n_ops = len(ms_sel)
    if n_ops > 0 and rng.random() < pm:
        # Mutate 1 to 2 random operations
        mut_cnt = max(1, min(3, n_ops // 20))
        for _ in range(mut_cnt):
            g_idx = rng.randrange(n_ops)
            cands = problem.ops[g_idx].candidates
            if len(cands) > 1:
                ms_sel[g_idx] = rng.randrange(len(cands))
    return os_seq, ms_sel


def _mutate_iga(chrom: Chromosome, problem: ProblemInstance, pm: float, rng: random.Random) -> Chromosome:
    """
    Smart neighborhood mutation for IGA:
    - OS: insertion or swap mutation.
    - MS: 70% probability to select minimum processing time candidate, 30% random alternative.
    """
    os_seq = list(chrom[0])
    ms_sel = list(chrom[1])
    n_os = len(os_seq)

    if n_os >= 2 and rng.random() < pm:
        if rng.random() < 0.55:
            # Insertion neighborhood move
            i = rng.randrange(n_os)
            j = rng.randrange(n_os)
            if i != j:
                val = os_seq.pop(i)
                os_seq.insert(j, val)
        else:
            # Swap neighborhood move
            i, j = rng.sample(range(n_os), 2)
            os_seq[i], os_seq[j] = os_seq[j], os_seq[i]

    n_ops = len(ms_sel)
    if n_ops > 0 and rng.random() < pm:
        mut_cnt = max(1, min(4, n_ops // 15 + 1))
        for _ in range(mut_cnt):
            g_idx = rng.randrange(n_ops)
            if g_idx in problem.locked_ops:
                continue
            cands = problem.ops[g_idx].candidates
            if len(cands) > 1:
                if rng.random() < 0.7:
                    # Pick candidate with shortest processing time (or second shortest if already shortest)
                    sorted_c = sorted(range(len(cands)), key=lambda idx: cands[idx][1])
                    ms_sel[g_idx] = sorted_c[0] if ms_sel[g_idx] != sorted_c[0] else sorted_c[1]
                else:
                    ms_sel[g_idx] = rng.randrange(len(cands))

    return os_seq, ms_sel


def _bottleneck_local_search(
    problem: ProblemInstance,
    chrom: Chromosome,
    cur_fit: float,
    weights: ObjectiveWeights,
    include_stability: bool,
    min_start_floor: float,
    rng: random.Random,
    max_trials: int = 14,
) -> Tuple[Chromosome, float, List[Tuple[int, int, float, float, float]], ScheduleMetrics]:
    """
    Lightweight bottleneck-machine local search on elite solution:
    Identifies operations on the makespan-defining or most-loaded machine and explores
    reassigning them to alternative candidate machines or shifting their OS position.
    """
    best_os = list(chrom[0])
    best_ms = list(chrom[1])
    best_dec = decode_chromosome(problem, best_os, best_ms, min_start_floor=min_start_floor)
    best_fit, best_metrics = evaluate_decoded(problem, best_dec, weights, include_stability=include_stability)

    # Identify bottleneck machine (machine reaching makespan or max load)
    m_end = [0.0] * len(problem.machines)
    m_ops: Dict[int, List[int]] = {m: [] for m in range(len(problem.machines))}
    for g_idx, m_idx, st, et, pt in best_dec:
        if et > m_end[m_idx]:
            m_end[m_idx] = et
        if g_idx not in problem.locked_ops and len(problem.ops[g_idx].candidates) > 1:
            m_ops[m_idx].append(g_idx)

    if not m_end:
        return (best_os, best_ms), best_fit, best_dec, best_metrics

    bottleneck_m = max(range(len(m_end)), key=lambda m: m_end[m])
    candidates_ops = m_ops.get(bottleneck_m, [])
    if not candidates_ops:
        # Fallback to any flexible unlocked op
        candidates_ops = [
            g for g, op in enumerate(problem.ops) if g not in problem.locked_ops and len(op.candidates) > 1
        ]

    if not candidates_ops:
        return (best_os, best_ms), best_fit, best_dec, best_metrics

    sample_ops = rng.sample(candidates_ops, min(max_trials, len(candidates_ops)))
    for g_idx in sample_ops:
        op = problem.ops[g_idx]
        orig_c = best_ms[g_idx]
        # Try alternative candidate machines ordered by machine end time + proc_time
        alt_indices = [c for c in range(len(op.candidates)) if c != orig_c]
        alt_indices.sort(key=lambda c: m_end[op.candidates[c][0]] + op.candidates[c][1])
        for alt_c in alt_indices[:2]:
            trial_ms = list(best_ms)
            trial_ms[g_idx] = alt_c
            dec = decode_chromosome(problem, best_os, trial_ms, min_start_floor=min_start_floor)
            fit, met = evaluate_decoded(problem, dec, weights, include_stability=include_stability)
            if fit < best_fit - 1e-6:
                best_ms = trial_ms
                best_fit = fit
                best_dec = dec
                best_metrics = met
                break

    # Also try a few OS insertion moves for critical-job speedup
    n_os = len(best_os)
    if n_os >= 3:
        for _ in range(min(6, max_trials // 2)):
            i = rng.randrange(n_os)
            j = rng.randrange(n_os)
            if i == j:
                continue
            trial_os = list(best_os)
            val = trial_os.pop(i)
            trial_os.insert(j, val)
            dec = decode_chromosome(problem, trial_os, best_ms, min_start_floor=min_start_floor)
            fit, met = evaluate_decoded(problem, dec, weights, include_stability=include_stability)
            if fit < best_fit - 1e-6:
                best_os = trial_os
                best_fit = fit
                best_dec = dec
                best_metrics = met

    return (best_os, best_ms), best_fit, best_dec, best_metrics


def _tournament_select(
    population: List[Chromosome],
    fitnesses: List[float],
    rng: random.Random,
    k: int = 3,
) -> Tuple[Chromosome, float]:
    n = len(population)
    idxs = rng.sample(range(n), min(k, n))
    best_i = min(idxs, key=lambda idx: fitnesses[idx])
    return population[best_i], fitnesses[best_i]


def solve_sga(
    problem: ProblemInstance,
    weights: ObjectiveWeights,
    ga_params: GAParams,
    include_stability: bool = False,
    min_start_floor: float = 0.0,
) -> Tuple[List[Tuple[int, int, float, float, float]], ScheduleMetrics, List[ConvergencePoint], float]:
    """Standard Genetic Algorithm (SGA): 100% random init + fixed Pc/Pm + basic elitism(1)."""
    t0 = time.perf_counter()
    rng = random.Random(ga_params.seed if ga_params.seed is not None else 42)
    calibrate_normalization_scales(problem, weights, min_start_floor=min_start_floor)

    os_template = _unlocked_os_template(problem)
    num_jobs = len(problem.orders)
    pop_size = ga_params.pop_size
    generations = ga_params.generations

    population = [_random_chromosome(problem, os_template, rng) for _ in range(pop_size)]

    def eval_pop(pop: List[Chromosome]):
        fits: List[float] = []
        decs = []
        mets: List[ScheduleMetrics] = []
        for os_s, ms_s in pop:
            d = decode_chromosome(problem, os_s, ms_s, min_start_floor=min_start_floor)
            f, m = evaluate_decoded(problem, d, weights, include_stability=include_stability)
            fits.append(f)
            decs.append(d)
            mets.append(m)
        return fits, decs, mets

    fitnesses, decoded_list, metrics_list = eval_pop(population)
    best_idx = min(range(pop_size), key=lambda i: fitnesses[i])
    global_best_chrom = (list(population[best_idx][0]), list(population[best_idx][1]))
    global_best_fit = fitnesses[best_idx]
    global_best_dec = decoded_list[best_idx]
    global_best_met = metrics_list[best_idx]

    convergence: List[ConvergencePoint] = [
        ConvergencePoint(
            generation=0,
            best_fitness=round(global_best_fit, 4),
            avg_fitness=round(sum(fitnesses) / pop_size, 4),
            best_makespan=global_best_met.makespan,
        )
    ]

    for gen in range(1, generations + 1):
        new_pop: List[Chromosome] = [(list(global_best_chrom[0]), list(global_best_chrom[1]))]
        while len(new_pop) < pop_size:
            p1, _ = _tournament_select(population, fitnesses, rng, k=2)
            p2, _ = _tournament_select(population, fitnesses, rng, k=2)
            if rng.random() < ga_params.pc:
                c1_os, c2_os = _pox_crossover(p1[0], p2[0], num_jobs, rng)
                c1_ms, c2_ms = _uniform_ms_crossover(p1[1], p2[1], rng)
                c1, c2 = (c1_os, c1_ms), (c2_os, c2_ms)
            else:
                c1 = (list(p1[0]), list(p1[1]))
                c2 = (list(p2[0]), list(p2[1]))

            c1 = _mutate_sga(c1, problem, ga_params.pm, rng)
            new_pop.append(c1)
            if len(new_pop) < pop_size:
                c2 = _mutate_sga(c2, problem, ga_params.pm, rng)
                new_pop.append(c2)

        population = new_pop
        fitnesses, decoded_list, metrics_list = eval_pop(population)
        gen_best_i = min(range(pop_size), key=lambda i: fitnesses[i])
        if fitnesses[gen_best_i] < global_best_fit:
            global_best_fit = fitnesses[gen_best_i]
            global_best_chrom = (list(population[gen_best_i][0]), list(population[gen_best_i][1]))
            global_best_dec = decoded_list[gen_best_i]
            global_best_met = metrics_list[gen_best_i]

        convergence.append(
            ConvergencePoint(
                generation=gen,
                best_fitness=round(global_best_fit, 4),
                avg_fitness=round(sum(fitnesses) / pop_size, 4),
                best_makespan=global_best_met.makespan,
            )
        )

    elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 2)
    return global_best_dec, global_best_met, convergence, elapsed_ms


def solve_iga(
    problem: ProblemInstance,
    weights: ObjectiveWeights,
    ga_params: GAParams,
    include_stability: bool = False,
    min_start_floor: float = 0.0,
    seed_chromosomes: Optional[List[Chromosome]] = None,
) -> Tuple[List[Tuple[int, int, float, float, float]], ScheduleMetrics, List[ConvergencePoint], float]:
    """
    Self-Developed Improved Genetic Algorithm (IGA):
    - 60% Heuristic Hybrid Init (30% Global Min-Load + 30% Local Min-Load/EDD) + 40% Random
    - Adaptive Pc/Pm dynamically scaled by individual fitness vs population mean & best
    - POX OS crossover + Uniform MS crossover + guided neighborhood mutation
    - Top-K Elitism + periodic bottleneck-machine local search
    """
    t0 = time.perf_counter()
    rng = random.Random(ga_params.seed if ga_params.seed is not None else 42)
    calibrate_normalization_scales(problem, weights, min_start_floor=min_start_floor)

    os_template = _unlocked_os_template(problem)
    num_jobs = len(problem.orders)
    pop_size = ga_params.pop_size
    generations = ga_params.generations
    elite_k = max(1, min(ga_params.elite_size, pop_size // 4))

    # Build initial population (supports optional baseline seed chromosomes for dynamic rescheduling)
    population: List[Chromosome] = []
    if seed_chromosomes:
        for sc in seed_chromosomes[: pop_size // 2]:
            population.append((list(sc[0]), list(sc[1])))

    remaining = pop_size - len(population)
    n_glb = int(round(remaining * 0.30))
    n_llb = int(round(remaining * 0.30))
    n_rand = max(0, remaining - n_glb - n_llb)

    for _ in range(n_glb):
        population.append(_global_load_balanced_chromosome(problem, os_template, rng))
    for _ in range(n_llb):
        population.append(_local_load_balanced_chromosome(problem, os_template, rng))
    for _ in range(n_rand):
        population.append(_random_chromosome(problem, os_template, rng))

    def eval_pop(pop: List[Chromosome]):
        fits: List[float] = []
        decs = []
        mets: List[ScheduleMetrics] = []
        for os_s, ms_s in pop:
            d = decode_chromosome(problem, os_s, ms_s, min_start_floor=min_start_floor)
            f, m = evaluate_decoded(problem, d, weights, include_stability=include_stability)
            fits.append(f)
            decs.append(d)
            mets.append(m)
        return fits, decs, mets

    fitnesses, decoded_list, metrics_list = eval_pop(population)
    ranked = sorted(range(pop_size), key=lambda i: fitnesses[i])
    best_i = ranked[0]
    global_best_chrom = (list(population[best_i][0]), list(population[best_i][1]))
    global_best_fit = fitnesses[best_i]
    global_best_dec = decoded_list[best_i]
    global_best_met = metrics_list[best_i]

    convergence: List[ConvergencePoint] = [
        ConvergencePoint(
            generation=0,
            best_fitness=round(global_best_fit, 4),
            avg_fitness=round(sum(fitnesses) / pop_size, 4),
            best_makespan=global_best_met.makespan,
        )
    ]

    pc_min, pc_max = min(ga_params.pc_min, ga_params.pc_max), max(ga_params.pc_min, ga_params.pc_max)
    pm_min, pm_max = min(ga_params.pm_min, ga_params.pm_max), max(ga_params.pm_min, ga_params.pm_max)

    stagnation = 0
    ls_interval = max(4, generations // 12)

    for gen in range(1, generations + 1):
        f_min = min(fitnesses)
        f_avg = sum(fitnesses) / pop_size
        denom = max(f_avg - f_min, 1e-6)

        # Top-K Elitism
        ranked = sorted(range(pop_size), key=lambda i: fitnesses[i])
        new_pop: List[Chromosome] = [
            (list(population[idx][0]), list(population[idx][1])) for idx in ranked[:elite_k]
        ]

        while len(new_pop) < pop_size:
            p1, f1 = _tournament_select(population, fitnesses, rng, k=3)
            p2, f2 = _tournament_select(population, fitnesses, rng, k=3)

            # Adaptive crossover probability Pc (lower for better pairs to preserve good genes)
            f_pair = min(f1, f2)
            if f_pair <= f_avg:
                pc_eff = pc_min + (pc_max - pc_min) * ((f_pair - f_min) / denom)
            else:
                pc_eff = pc_max

            if rng.random() < pc_eff:
                c1_os, c2_os = _pox_crossover(p1[0], p2[0], num_jobs, rng)
                c1_ms, c2_ms = _uniform_ms_crossover(p1[1], p2[1], rng)
                c1, c2 = (c1_os, c1_ms), (c2_os, c2_ms)
            else:
                c1 = (list(p1[0]), list(p1[1]))
                c2 = (list(p2[0]), list(p2[1]))

            # Adaptive mutation probability Pm (higher under stagnation or poor parent fitness)
            stagnation_boost = min(0.12, stagnation * 0.01)
            pm_1 = (
                pm_min + (pm_max - pm_min) * ((f1 - f_min) / denom)
                if f1 <= f_avg
                else pm_max
            )
            pm_2 = (
                pm_min + (pm_max - pm_min) * ((f2 - f_min) / denom)
                if f2 <= f_avg
                else pm_max
            )
            c1 = _mutate_iga(c1, problem, min(0.85, pm_1 + stagnation_boost), rng)
            new_pop.append(c1)
            if len(new_pop) < pop_size:
                c2 = _mutate_iga(c2, problem, min(0.85, pm_2 + stagnation_boost), rng)
                new_pop.append(c2)

        population = new_pop
        fitnesses, decoded_list, metrics_list = eval_pop(population)
        gen_best_i = min(range(pop_size), key=lambda i: fitnesses[i])

        improved = False
        if fitnesses[gen_best_i] < global_best_fit - 1e-6:
            global_best_fit = fitnesses[gen_best_i]
            global_best_chrom = (list(population[gen_best_i][0]), list(population[gen_best_i][1]))
            global_best_dec = decoded_list[gen_best_i]
            global_best_met = metrics_list[gen_best_i]
            improved = True

        # Periodic bottleneck local search on global best elite
        if gen % ls_interval == 0 or gen == generations:
            ls_chrom, ls_fit, ls_dec, ls_met = _bottleneck_local_search(
                problem,
                global_best_chrom,
                global_best_fit,
                weights,
                include_stability=include_stability,
                min_start_floor=min_start_floor,
                rng=rng,
            )
            if ls_fit < global_best_fit - 1e-6:
                global_best_chrom = ls_chrom
                global_best_fit = ls_fit
                global_best_dec = ls_dec
                global_best_met = ls_met
                population[0] = (list(ls_chrom[0]), list(ls_chrom[1]))
                fitnesses[0] = ls_fit
                improved = True

        stagnation = 0 if improved else stagnation + 1

        convergence.append(
            ConvergencePoint(
                generation=gen,
                best_fitness=round(global_best_fit, 4),
                avg_fitness=round(sum(fitnesses) / pop_size, 4),
                best_makespan=global_best_met.makespan,
            )
        )

    elapsed_ms = round((time.perf_counter() - t0) * 1000.0, 2)
    return global_best_dec, global_best_met, convergence, elapsed_ms
