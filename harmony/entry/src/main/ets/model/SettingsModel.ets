export interface AppSettings {
  smoothPlayback: boolean;
  backgroundCheck: boolean;
  lastUpdated: number;
}

export class SettingsRepository {
  private settings: AppSettings = {
    smoothPlayback: true,
    backgroundCheck: false,
    lastUpdated: Date.now()
  };

  read(): AppSettings {
    return { smoothPlayback: this.settings.smoothPlayback, backgroundCheck: this.settings.backgroundCheck, lastUpdated: this.settings.lastUpdated };
  }

  update(next: AppSettings): void {
    this.settings = {
      smoothPlayback: next.smoothPlayback,
      backgroundCheck: next.backgroundCheck,
      lastUpdated: Date.now()
    };
  }
}