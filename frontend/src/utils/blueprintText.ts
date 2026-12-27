/** Quick check before asking the backend: the game's text starts with a version digit and compressed JSON, or is JSON. */
export function looksLikeBlueprint(text: string): boolean {
  const start = text.trimStart().slice(0, 2000);
  return /^0e[A-Za-z0-9+/]{8}/.test(start) || /^\{\s*"blueprint(_book)?"/.test(start);
}
