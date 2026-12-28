import { describe, expect, it } from 'vitest';
import { missingChoices, type SchemeAnswers } from './missingChoices';

const COMPLETE: SchemeAnswers = {
  goal: 'PACKS',
  hasPacks: true,
  perMinute: 60,
  hasPowerPlantSize: false,
  arrangement: 'MAIN_BUS',
  canUseRobots: true,
  hasRobotChoice: true,
  hasLabs: false,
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

  it('names a single skipped choice', () => {
    expect(missingChoices({ ...COMPLETE, hasLabs: undefined })).toEqual([{ label: 'Laboratoria: z nimi czy bez', part: 'scheme-labs' }]);
    expect(partsOf({ isFlooringDecided: false })).toEqual(['scheme-flooring']);
  });

  it('lists everything in the order of the dialog', () => {
    const nothing = { perMinute: undefined, arrangement: undefined, hasRobotChoice: false, hasLabs: undefined, hasBelt: false, hasSmelting: false, isModulesDecided: false, isFlooringDecided: false, isDefenceDecided: false, isPowerDecided: false };
    expect(partsOf(nothing)).toEqual(['scheme-goal', 'scheme-style', 'scheme-robots', 'scheme-labs', 'scheme-belts', 'scheme-smelting', 'scheme-modules', 'scheme-flooring', 'scheme-defence', 'scheme-power']);
  });

  it('asks for nothing more with laboratories', () => {
    expect(partsOf({ hasLabs: true })).toEqual([]);
  });

  it('leaves out questions that the dialog does not show', () => {
    expect(partsOf({ hasLabs: undefined, hasPacks: false })).toEqual(['scheme-goal']);
    expect(partsOf({ hasLabs: undefined, goal: 'CALCULATOR', perMinute: undefined })).toEqual([]);
    expect(partsOf({ canPave: false, isFlooringDecided: false })).toEqual([]);
    expect(partsOf({ canUseRobots: false, hasRobotChoice: false })).toEqual([]);
    expect(partsOf({ goal: 'POWER', hasPowerPlantSize: true, hasSmelting: false, hasRobotChoice: false, isModulesDecided: false, isFlooringDecided: false, isDefenceDecided: false })).toEqual([]);
    expect(partsOf({ canDefend: false, isDefenceDecided: false })).toEqual([]);
  });

  it('asks how good the chosen modules are', () => {
    expect(partsOf({ lacksModuleTier: true })).toEqual(['scheme-modules']);
    expect(partsOf({ goal: 'POWER', hasPowerPlantSize: true, isModulesDecided: false })).toEqual([]);
  });

  it('asks for the size of a power plant that stands alone', () => {
    expect(partsOf({ goal: 'POWER' })).toEqual(['scheme-power']);
  });
});
