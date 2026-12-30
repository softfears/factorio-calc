"""Solves the linear programs of DualSimplexSolverTest with HiGHS, an independent solver, and writes down their optimum.

    pip install scipy
    python reference.py ../../backend/src/test/resources/linear-programs.json

Programs are kept as they are, so new ones can be added to the file by hand. Each means: minimise costs * x, where every
row [bound, {variable: coefficient}] demands sum(coefficient * x) >= bound and x >= 0. No optimum: the rows contradict
each other.
"""
import json
import sys

import numpy as np
from scipy.optimize import linprog
from scipy.sparse import lil_matrix

INFEASIBLE = 2


def optimum(program):
    rows = program["rows"]
    matrix = lil_matrix((len(rows), len(program["costs"])))
    for i, (_, coefficients) in enumerate(rows):
        for variable, value in coefficients.items():
            matrix[i, int(variable)] = -value
    result = linprog(program["costs"], A_ub=matrix.tocsr(), b_ub=-np.array([bound for bound, _ in rows]), method="highs",
                     options={"primal_feasibility_tolerance": 1e-10, "dual_feasibility_tolerance": 1e-10})
    if result.status not in (0, INFEASIBLE):
        raise ValueError(f"{program['name']}: {result.message}")
    return None if result.status == INFEASIBLE else result.fun


def main(path):
    with open(path, encoding="utf-8") as file:
        programs = json.load(file)
    for program in programs:
        program["optimum"] = optimum(program)
    with open(path, "w", encoding="utf-8") as file:
        file.write("[\n" + ",\n".join(json.dumps(p, separators=(",", ":")) for p in programs) + "\n]\n")
    print(f"{len(programs)} programs, {sum(p['optimum'] is None for p in programs)} without a solution")


if __name__ == "__main__":
    main(sys.argv[1])
