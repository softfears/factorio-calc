import { History } from 'lucide-react';
import { useState } from 'react';
import { Button } from '../../components/Button';
import { listDrafts } from '../../stores/projectStorage';
import { useProjectStore } from '../../stores/projectStore';

/** Brings back the newest unsaved work of an earlier visit; nothing when there is none. */
export function ResumeDraft() {
  const [draft] = useState(() => listDrafts()[0]);
  const resume = useProjectStore((state) => state.resume);
  if (!draft) return null;
  return (
    <Button variant="ghost" icon={History} onClick={() => resume(draft)}>
      Wróć do niezapisanej pracy: „{draft.state.name}”
    </Button>
  );
}
