export interface SourceConfig {
  name: string;
  url: string;
  enabled: boolean;
  status: string;
}

export interface MediaCard {
  title: string;
  subtitle: string;
  source: string;
  cover: string;
  playUrl: string;
}

export class MediaRepository {
  private static sourceList: Array<SourceConfig> = [
    { name: '示例开放电影', url: 'https://example.invalid/catalog.json', enabled: true, status: '待连接' },
    { name: '自定义源', url: '', enabled: false, status: '未配置' }
  ];

  private static catalog: Array<MediaCard> = [
    { title: 'Big Buck Bunny', subtitle: '开放电影 · 720p', source: '示例开放电影', cover: 'BBB', playUrl: 'https://example.com/video.m3u8' },
    { title: 'Sintel', subtitle: '开放电影 · 480p', source: '示例开放电影', cover: 'SNT', playUrl: 'https://example.com/sintel.m3u8' },
    { title: '我的播放列表', subtitle: '等待接入源后显示', source: '本地', cover: 'TV', playUrl: '' }
  ];

  static listSources(): Array<SourceConfig> {
    return this.sourceList.map((item: SourceConfig) => ({
      name: item.name, url: item.url, enabled: item.enabled, status: item.status
    }));
  }

  static addSource(name: string, url: string): boolean {
    const cleanName = name.trim();
    const cleanUrl = url.trim();
    if (cleanName.length === 0 || !cleanUrl.startsWith('https://')) {
      return false;
    }
    if (this.sourceList.some((item: SourceConfig) => item.url === cleanUrl)) {
      return false;
    }
    this.sourceList.push({ name: cleanName, url: cleanUrl, enabled: true, status: '待检查' });
    return true;
  }

  static removeSource(name: string): void {
    this.sourceList = this.sourceList.filter((item: SourceConfig) => item.name !== name);
  }

  static setSourceEnabled(name: string, enabled: boolean): void {
    this.sourceList = this.sourceList.map((item: SourceConfig) => {
      if (item.name === name) {
        return { name: item.name, url: item.url, enabled, status: enabled ? '待检查' : '已停用' };
      }
      return item;
    });
  }

  static featured(): Array<MediaCard> {
    return this.catalog.slice();
  }

  static search(keyword: string): Array<MediaCard> {
    const key = keyword.trim().toLowerCase();
    if (key.length === 0) {
      return this.featured();
    }
    return this.catalog.filter((item: MediaCard) =>
      item.title.toLowerCase().includes(key) ||
      item.subtitle.toLowerCase().includes(key) ||
      item.source.toLowerCase().includes(key)
    );
  }
}