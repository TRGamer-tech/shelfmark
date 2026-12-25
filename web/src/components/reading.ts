"use client";

import { createContext } from "react";

/** Whether a reading session is running (timer.tsx): then the sand in the hourglass runs too. */
export const ReadingSession = createContext(false);
