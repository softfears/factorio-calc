import { describe, expect, it } from 'vitest';
import { missingChoices, type SchemeAnswers } from './missingChoices';

const COMPLETE: SchemeAnswers = {
  goal: 'PACKS',
  hasPacks: true,
  hasEnough: false,
  perMinute: 60,
  hasParts: false,
  hasStocks: false,
  hasFillingTime: false,
  hasPowerPlantSize: false,
  arrangement: 'MAIN_BUS',
  canUseRobots: true,
  hasRobotChoice: true,
  hasLabs: false,
  hasLabSpeed: true,
  canHavePartsLine: true,
  hasPartsLine: false,
  hasPartRates: false,
  hasPartsLineSide: true,
  isPartsBeside: false,
  hasAssembler: true,
  hasInserter: true,
  hasBelt: true,
  hasSmelting: true,
  isModulesDecided: true,
  lacksModuleTier: false,
  canPave: true,
  isFlooringDecided: true,
  canDefend: true,
  isDefenceDecided: true,
  isPowerDecided: true,
};
const partsOf = (changes: Partial<SchemeAnswers>) => missingChoices({ ...COMPLETE, ...changes }).map(({ part }) => part);

describe('missingChoices', () => {
  it('is empty once everything is chosen, also when the choice is to go without', () => {
    expect(partsOf({})).toEqual([]);
  });

  it('asks for more than the base already makes', () => {
    expect(partsOf({ hasEnough: true })).toEqual(['scheme-goal']);
    expect(partsOf({ goal: 'PRODUCTS', hasEnough: true })).toEqual([]);
  });

  it('names a single skipped choice', () => {
    expect(missingChoices({ ...COMPLETE, hasLabs: undefined })).toEqual([{ label: 'Laboratoria: z nimi czy bez', part: 'scheme-labs' }]);
    expect(partsOf({ isFlooringDecided: false })).toEqual(['scheme-flooring']);
  });

  it('lists everything in the order of the dialog', () => {
    const nothing = { perMinute: undefined, arrangement: undefined, hasRobotChoice: false, hasLabs: undefined, hasAssembler: false, hasInserter: false, hasBelt: false, hasSmelting: false, isModulesDecided: false, isFlooringDecided: false, isDefenceDecided: false, isPowerDecided: false };
    expect(partsOf(nothing)).toEqual(['scheme-goal', 'scheme-style', 'scheme-robots', 'scheme-labs', 'scheme-assemblers', 'scheme-inserters', 'scheme-belts', 'scheme-smelting', 'scheme-modules', 'scheme-flooring', 'scheme-defence', 'scheme-power']);
  });

  it('asks how fast the laboratories are, but only when there are any', () => {
    expect(partsOf({ hasLabs: true })).toEqual([]);
    expect(partsOf({ hasLabs: true, hasLabSpeed: false })).toEqual(['scheme-labs']);
    expect(partsOf({ hasLabs: false, hasLabSpeed: false })).toEqual([]);
  });

  it('asks what a line of parts beside the factory makes', () => {
    expect(partsOf({ hasPartsLine: undefined })).toEqual(['scheme-parts-line']);
    expect(partsOf({ hasPartsLine: undefined, canHavePartsLine: false })).toEqual([]);
    expect(missingChoices({ ...COMPLETE, hasPartsLine: true }).map(({ label }) => label)).toEqual(['Części, które ma robić linia']);
    expect(missingChoices({ ...COMPLETE, hasPartsLine: true, hasParts: true }).map(({ label }) => label)).toEqual(['Ile każdej części na minutę lub sekundę']);
    expect(partsOf({ hasPartsLine: true, hasParts: true, hasPartRates: true })).toEqual([]);
    expect(missingChoices({ ...COMPLETE, hasPartsLine: true, hasParts: true, hasPartRates: true, hasPartsLineSide: false }).map(({ label }) => label)).toEqual(['Linia części: po której stronie fabryki']);
    expect(partsOf({ hasPartsLineSide: false })).toEqual([]);
    expect(partsOf({ hasPartsLineSide: false, isPartsBeside: true, canHavePartsLine: false })).toEqual(['scheme-parts-line']);
  });

  it('leaves out questions that the dialog does not show', () => {
    expect(partsOf({ hasLabs: undefined, hasPacks: false })).toEqual(['scheme-goal']);
    expect(partsOf({ hasLabs: undefined, goal: 'CALCULATOR', perMinute: undefined })).toEqual([]);
    expect(partsOf({ canPave: false, isFlooringDecided: false })).toEqual([]);
    expect(partsOf({ canUseRobots: false, hasRobotChoice: false })).toEqual([]);
    expect(partsOf({ goal: 'POWER', hasPowerPlantSize: true, hasAssembler: false, hasInserter: false, hasSmelting: false, hasRobotChoice: false, isModulesDecided: false, isFlooringDecided: false, isDefenceDecided: false })).toEqual([]);
    expect(partsOf({ canDefend: false, isDefenceDecided: false })).toEqual([]);
  });

  it('asks for parts, their amounts and the time in which the chests fill', () => {
    const labels = (changes: Partial<SchemeAnswers>) => missingChoices({ ...COMPLETE, goal: 'PARTS', ...changes }).map(({ label }) => label);
    expect(labels({})).toEqual(['Części, które ma robić fabryka', 'W ile minut napełnić skrzynie']);
    expect(labels({ hasParts: true, hasFillingTime: true })).toEqual(['Ile sztuk każdej części']);
    expect(labels({ hasParts: true, hasStocks: true, hasFillingTime: true, hasLabs: undefined })).toEqual([]);
  });

  it('asks how good the chosen modules are', () => {
    expect(partsOf({ lacksModuleTier: true })).toEqual(['scheme-modules']);
    expect(partsOf({ goal: 'POWER', hasPowerPlantSize: true, isModulesDecided: false })).toEqual([]);
  });

  it('asks for the size of a power plant that stands alone', () => {
    expect(partsOf({ goal: 'POWER' })).toEqual(['scheme-power']);
  });
});
