import { describe, expect, it } from 'vitest';
import type { MapMachine, WorldMap } from '../../types/world';
import { boundsOf, boxAround, fit, gameLink, layersOf, machineAt, toTile, zoomAt } from './worldMapView';

const frame = { width: 400, height: 200 };
const machine = (x: number, y: number) => ({ x, y, width: 3, height: 3 }) as MapMachine;

describe('the map of a world', () => {
  it('shows everything at first', () => {
    const view = fit({ left: -100, top: 0, right: 100, bottom: 50 }, frame, 0);
    expect(view).toEqual({ scale: 2, x: 0, y: 25 });
    expect(boundsOf([])).toBeUndefined();
  });

  it('does not zoom too far into a single place', () => {
    const box = boxAround([{ x: 5, y: 5 }]);
    expect(box && fit(box, { width: 4000, height: 4000 })).toEqual({ scale: 12, x: 5, y: 5 });
  });

  it('keeps the tile under the pointer while zooming', () => {
    const view = { scale: 2, x: 10, y: 20 };
    const at = { x: 30, y: 180 };
    const zoomed = zoomAt(view, frame, at, 3);
    expect(zoomed.scale).toBe(6);
    expect(toTile(zoomed, frame, at).x).toBeCloseTo(toTile(view, frame, at).x);
    expect(toTile(zoomed, frame, at).y).toBeCloseTo(toTile(view, frame, at).y);
  });

  it('finds the machine under the pointer', () => {
    const machines = [machine(0, 0), machine(3, 0)];
    expect(machineAt(machines, { x: 3, y: 2.9 })).toBe(machines[1]);
    expect(machineAt(machines, { x: 1, y: 3 })).toBeUndefined();
  });

  it('draws only buildings of the chosen surface', () => {
    const map: WorldMap = {
      names: [
        { name: 'transport-belt', type: 'transport-belt' },
        { name: 'pipe', type: 'pipe' },
      ],
      drawing: [
        [0, 0, 1, 2, 1, 1, 0],
        [0, 0, 2, 2, 1, 1, 0],
        [0, 1, 3, 2, 1, 1, 0],
        [1, 1, 9, 9, 1, 1, 0],
      ],
      machines: [],
    };
    expect(layersOf(map, 0).map(({ boxes }) => [...boxes])).toEqual([
      [1, 2, 1, 1, 2, 2, 1, 1],
      [3, 2, 1, 1],
    ]);
  });

  it('writes a link that the chat of the game understands', () => {
    expect(gameLink({ x: 176.5, y: -15.4 }, 'nauvis')).toBe('[gps=177,-15,nauvis]');
  });
});
