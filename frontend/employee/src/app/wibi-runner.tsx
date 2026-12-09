"use client";

import { useState } from "react";
import styles from "./not-found.module.css";

export function WibiRunner() {
  const [running, setRunning] = useState(true);

  return (
    <div className={styles.runner} data-running={running}>
      <div className={styles.stage} aria-hidden="true">
        <div className={styles.track}>
          <div className={styles.sprite} />
          <div className={styles.shadow} />
        </div>
      </div>
      <button className={styles.motionToggle} type="button" onClick={() => setRunning(!running)}>
        {running ? "위비 애니메이션 멈추기" : "위비 애니메이션 재생"}
      </button>
    </div>
  );
}
