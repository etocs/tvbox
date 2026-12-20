export interface SourceItem {
  id: string;
  name: string;
  url: string;
  enabled: boolean;
}

export class SourceRepository {
  private sources: Array<SourceItem> = [{
    id: 'demo',
    name: '示例源',
    url: 'https://example.com/tvbox.json',
    enabled: true
  }];

  list(): Array<SourceItem> {
    return this.sources.slice();
  }

  add(name: string, url: string): void {
    const cleanName = name.trim();
    const cleanUrl = url.trim();
    if (cleanName.length === 0 || cleanUrl.length === 0) {
      return;
    }
    this.sources.push({
      id: Date.now().toString(),
      name: cleanName,
      url: cleanUrl,
      enabled: true
    });
  }

  remove(id: string): void {
    this.sources = this.sources.filter((item: SourceItem) => item.id !== id);
  }

  toggle(id: string): void {
    this.sources = this.sources.map((item: SourceItem) => {
      if (item.id === id) {
        return { id: item.id, name: item.name, url: item.url, enabled: !item.enabled };
      }
      return item;
    });
  }
}