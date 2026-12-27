import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { projectApi } from '../services/api';
import { ApiError } from '../services/http';
import { contentOf, useProjectStore } from '../stores/projectStore';
import { showError, useToastStore } from '../stores/toastStore';
import { downloadBlob, projectFileName } from '../utils/files';

const PROJECTS = ['projects'];

export function useProjectList(enabled: boolean) {
  return useQuery({ queryKey: PROJECTS, queryFn: ({ signal }) => projectApi.list(signal), enabled });
}

export function useProjectActions() {
  const client = useQueryClient();
  const refreshList = () => client.invalidateQueries({ queryKey: PROJECTS });
  const notify = (message: string) => useToastStore.getState().show({ tone: 'success', message });

  const save = useMutation({
    mutationFn: async () => {
      const state = useProjectStore.getState();
      const content = contentOf(state);
      const { projectId, version } = state;
      const project =
        projectId !== undefined && version !== undefined
          ? await projectApi.update(projectId, version, content)
          : await projectApi.create(content);
      useProjectStore.getState().markSaved(project, content);
      return project;
    },
    onSuccess: (project) => {
      notify(`Zapisano projekt „${project.name}”.`);
      return refreshList();
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 404) {
        useProjectStore.getState().detach();
        showError(new Error('Tego projektu nie ma już na serwerze. Zapisz ponownie, aby utworzyć go od nowa.'));
      } else {
        showError(error);
      }
    },
  });

  const open = useMutation({
    mutationFn: projectApi.get,
    onSuccess: (project) => useProjectStore.getState().open(project),
    onError: showError,
  });

  const duplicate = useMutation({
    mutationFn: projectApi.duplicate,
    onSuccess: (project) => {
      notify(`Utworzono kopię „${project.name}”.`);
      return refreshList();
    },
    onError: showError,
  });

  const remove = useMutation({
    mutationFn: projectApi.remove,
    onSuccess: (_, id) => {
      if (useProjectStore.getState().projectId === id) useProjectStore.getState().detach();
      return refreshList();
    },
    onError: showError,
  });

  const exportFile = useMutation({
    mutationFn: async ({ id, name }: { id: string; name: string }) =>
      downloadBlob(await projectApi.exportFile(id), projectFileName(name)),
    onError: showError,
  });

  const importFile = useMutation({
    mutationFn: async (file: File) => {
      let content: unknown;
      try {
        content = JSON.parse(await file.text());
      } catch {
        throw new Error('Wybrany plik nie jest poprawnym plikiem JSON.');
      }
      try {
        return await projectApi.importFile(content);
      } catch (error) {
        if (error instanceof ApiError && error.status === 400) {
          throw new Error('Ten plik nie zawiera poprawnego projektu Factory Planner.', { cause: error });
        }
        throw error;
      }
    },
    onSuccess: (project) => {
      useProjectStore.getState().open(project);
      notify(`Zaimportowano projekt „${project.name}”.`);
      return refreshList();
    },
    onError: showError,
  });

  return { save, open, duplicate, remove, exportFile, importFile };
}
