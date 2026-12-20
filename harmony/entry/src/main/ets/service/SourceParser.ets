import { MediaCard } from './MediaRepository';

export class SourceParser {
  static parseCatalog(raw: string, sourceName: string): Array<MediaCard> {
    const value: Object = JSON.parse(raw) as Object;
    const result: Array<MediaCard> = [];
    const items: Array<Object> = (value['list'] as Array<Object>) || [];
    items.forEach((item: Object) => {
      const title = String(item['name'] || item['title'] || '').trim();
      const playUrl = String(item['url'] || item['playUrl'] || '').trim();
      if (title.length > 0) {
        result.push({
          title,
          subtitle: String(item['type'] || '媒体源'),
          source: sourceName,
          cover: 'TV'
        });
      }
    });
    return result;
  }
}