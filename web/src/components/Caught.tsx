"use client";

// Catches an error while something of the page is drawn, and draws something else in its place. React asks for a class here.

import { Component } from "react";
import type { ReactNode } from "react";

interface Props {
  instead: (error: Error) => ReactNode;
  children: ReactNode;
}

export class Caught extends Component<Props, { error: Error | null }> {
  state = { error: null as Error | null };

  static getDerivedStateFromError(error: unknown) {
    return { error: error instanceof Error ? error : new Error(String(error)) };
  }

  render() {
    const { error } = this.state;
    return error ? this.props.instead(error) : this.props.children;
  }
}
