export interface HistoryItem {
  title: string;
  uri: string;
  playedAt: number;
}

export class HistoryRepository {
  private items: Array<HistoryItem> = [];

  list(): Array<HistoryItem> {
    return this.items.slice();
  }

  remember(title: string, uri: string): void {
    const filtered = this.items.filter((item: HistoryItem) => item.uri !== uri);
    filtered.unshift({ title, uri, playedAt: Date.now() });
    this.items = filtered.slice(0, 50);
  }

  clear(): void {
    this.items = [];
  }
}