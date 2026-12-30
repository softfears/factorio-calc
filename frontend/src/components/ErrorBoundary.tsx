import { Component, type ErrorInfo, type ReactNode } from 'react';
import { Button } from './Button';
import { EmptyState } from './Section';

/** Keeps the rest of the application alive when a page fails, instead of leaving a blank window. */
export class ErrorBoundary extends Component<{ children: ReactNode }, { hasFailed: boolean }> {
  override state = { hasFailed: false };

  static getDerivedStateFromError() {
    return { hasFailed: true };
  }

  override componentDidCatch(error: Error, { componentStack }: ErrorInfo) {
    console.error('The page failed to draw.', error, componentStack);
  }

  override render() {
    if (!this.state.hasFailed) return this.props.children;
    return (
      <EmptyState title="Coś poszło nie tak" action={<Button onClick={() => window.location.reload()}>Wczytaj stronę ponownie</Button>}>
        Ta zakładka przestała działać. Projekt jest zachowany w tej karcie przeglądarki, więc po wczytaniu strony będzie na miejscu.
      </EmptyState>
    );
  }
}
