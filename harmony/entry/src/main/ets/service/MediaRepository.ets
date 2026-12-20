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
}

export class MediaRepository {
  private static sourceList: Array<SourceConfig> = [
    { name: '示例开放电影', url: 'https://example.invalid/catalog.json', enabled: true, status: '待连接' },
    { name: '自定义源', url: '', enabled: false, status: '未配置' }
  ];

  private static catalog: Array<MediaCard> = [
    { title: 'Big Buck Bunny', subtitle: '开放电影 · 720p', source: '示例开放电影', cover: 'BBB' },
    { title: 'Sintel', subtitle: '开放电影 · 480p', source: '示例开放电影', cover: 'SNT' },
    { title: '我的播放列表', subtitle: '等待接入源后显示', source: '本地', cover: 'TV' }
  ];

  static listSources(): Array<SourceConfig> {
    return this.sourceList.map((item) => ({
      name: item.name, url: item.url, enabled: item.enabled, status: item.status
    }));
  }

  static featured(): Array<MediaCard> {
    return this.catalog.slice();
  }

  static search(keyword: string): Array<MediaCard> {
    if (keyword.trim().length === 0) {
      return this.featured();
    }
    const key = keyword.trim().toLowerCase();
    return this.catalog.filter((item) =>
      item.title.toLowerCase().includes(key) ||
      item.subtitle.toLowerCase().includes(key) ||
      item.source.toLowerCase().includes(key)
    );
  }
}