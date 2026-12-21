import { MediaRepository, MediaCard, SourceConfig } from '../service/MediaRepository';
import { HttpService } from '../service/HttpService';
import { SourceParser } from '../service/SourceParser';
import { HistoryItem, HistoryRepository } from '../model/HistoryModel';

@Entry
@Component
struct Index {
  @State activeTab: number = 0;
  @State keyword: string = '';
  @State sources: Array<SourceConfig> = [];
  @State cards: Array<MediaCard> = [];
  @State history: Array<HistoryItem> = [];
  @State sourceName: string = '';
  @State sourceUrl: string = '';
  @State sourceMessage: string = '';
  @State sourceChecking: boolean = false;
  @State sourceError: string = '';
  @State sourceSuccess: string = '';
  @State smoothPlayback: boolean = true;
  @State backgroundCheck: boolean = false;
  private historyRepository: HistoryRepository = new HistoryRepository();
  private httpService: HttpService = new HttpService();

  aboutToAppear(): void {
    this.reload();
  }

  private reload(): void {
    this.sources = MediaRepository.listSources();
    this.cards = MediaRepository.featured();
    this.history = this.historyRepository.list();
  }

  private showTab(tab: number): void {
    this.activeTab = tab;
    if (tab === 0) {
      this.cards = MediaRepository.search(this.keyword);
    }
  }

  private search(): void {
    this.cards = MediaRepository.search(this.keyword);
  }

  private addSource(): void {
    const added = MediaRepository.addSource(this.sourceName, this.sourceUrl);
    this.sourceMessage = added ? '源已添加，可以点击“检查”加载内容' : '请输入唯一的 HTTPS 地址和源名称';
    if (added) {
      this.sourceName = '';
      this.sourceUrl = '';
      this.sources = MediaRepository.listSources();
    }
  }

  private toggleSource(source: SourceConfig): void {
    MediaRepository.setSourceEnabled(source.name, !source.enabled);
    this.sources = MediaRepository.listSources();
  }

  private removeSource(source: SourceConfig): void {
    MediaRepository.removeSource(source.name);
    this.sources = MediaRepository.listSources();
  }

  private async checkSource(source: SourceConfig): Promise<void> {
    if (!source.enabled || source.url.length === 0) {
      this.sourceError = source.name + ' 未启用或没有 HTTPS 地址';
      this.sourceSuccess = '';
      return;
    }
    this.sourceChecking = true;
    this.sourceError = '';
    this.sourceSuccess = '';
    try {
      const raw: string = await this.httpService.getText(source.url);
      const parsed: Array<MediaCard> = SourceParser.parseCatalog(raw, source.name);
      if (parsed.length === 0) {
        this.sourceError = source.name + ' 请求成功，但没有识别到可播放内容';
        return;
      }
      this.cards = parsed;
      this.sourceSuccess = source.name + ' 加载成功，解析 ' + parsed.length.toString() + ' 项';
      this.activeTab = 0;
    } catch (_error) {
      this.sourceError = source.name + ' 加载失败，请检查地址、网络或稍后重试';
    } finally {
      this.sourceChecking = false;
    }
  }

  private play(card: MediaCard): void {
    if (card.playUrl.length > 0) {
      this.historyRepository.remember(card.title, card.playUrl);
      this.history = this.historyRepository.list();
    }
    this.activeTab = 2;
  }

  @Builder
  private header() {
    Row() {
      Column({ space: 3 }) {
        Text('TVBOX').fontSize(23).fontWeight(FontWeight.Bold).fontColor(Color.White);
        Text('HarmonyOS 原生版').fontSize(11).fontColor('#A9C5E8');
      }.alignItems(HorizontalAlign.Start);
      Blank();
      Text('在线媒体中心').fontSize(12).fontColor('#BFD5F1');
    }
    .width('100%').padding({ left: 24, right: 24, top: 18, bottom: 18 }).backgroundColor('#101A2C');
  }

  @Builder
  private tabBar() {
    Row({ space: 8 }) {
      this.tabButton('首页', 0);
      this.tabButton('源管理', 1);
      this.tabButton('历史', 2);
      this.tabButton('设置', 3);
    }
    .width('100%').padding({ left: 18, right: 18, top: 10, bottom: 10 }).backgroundColor('#101A2C');
  }

  @Builder
  private tabButton(label: string, tab: number) {
    Button(label)
      .layoutWeight(1).height(38).fontSize(14)
      .fontColor(this.activeTab === tab ? '#FFFFFF' : '#93A7C3')
      .backgroundColor(this.activeTab === tab ? '#2F7CF6' : '#1A2A43')
      .borderRadius(9).onClick(() => this.showTab(tab));
  }

  @Builder
  private homePanel() {
    Column({ space: 16 }) {
      Column({ space: 4 }) {
        Text('发现内容').fontSize(27).fontWeight(FontWeight.Bold).fontColor('#F5F8FF');
        Text('从启用的媒体源中快速搜索和播放').fontSize(13).fontColor('#8FA6C5');
      }.width('100%').alignItems(HorizontalAlign.Start);

      Row({ space: 8 }) {
        TextInput({ placeholder: '搜索片名、类型或源名称', text: this.keyword })
          .layoutWeight(1).height(46).fontColor('#EAF2FF').backgroundColor('#1A2A43')
          .onChange((value: string) => { this.keyword = value; });
        Button('搜索').height(46).fontColor(Color.White).backgroundColor('#2F7CF6')
          .onClick(() => this.search());
      }.width('100%');

      if (this.sourceSuccess.length > 0) {
        Text(this.sourceSuccess).fontSize(12).fontColor('#52D39A').width('100%');
      }
      if (this.sourceError.length > 0) {
        Text(this.sourceError).fontSize(12).fontColor('#FF9B9B').width('100%');
      }

      Row({ space: 10 }) {
        Column({ space: 3 }) {
          Text(this.sources.filter((source: SourceConfig) => source.enabled).length.toString())
            .fontSize(25).fontWeight(FontWeight.Bold).fontColor('#FFFFFF');
          Text('启用源').fontSize(12).fontColor('#91A6C3');
        }.layoutWeight(1).padding(14).backgroundColor('#1A2A43').borderRadius(12);
        Column({ space: 3 }) {
          Text(this.cards.length.toString()).fontSize(25).fontWeight(FontWeight.Bold).fontColor('#FFFFFF');
          Text('可浏览内容').fontSize(12).fontColor('#91A6C3');
        }.layoutWeight(1).padding(14).backgroundColor('#1A2A43').borderRadius(12);
        Column({ space: 3 }) {
          Text(this.history.length.toString()).fontSize(25).fontWeight(FontWeight.Bold).fontColor('#FFFFFF');
          Text('播放记录').fontSize(12).fontColor('#91A6C3');
        }.layoutWeight(1).padding(14).backgroundColor('#1A2A43').borderRadius(12);
      }.width('100%');

      ForEach(this.cards, (card: MediaCard) => {
        Row({ space: 14 }) {
          Column() {
            Text(card.cover).fontSize(18).fontWeight(FontWeight.Bold).fontColor('#FFFFFF');
          }.width(76).height(76).justifyContent(FlexAlign.Center).backgroundColor('#24508A').borderRadius(14);
          Column({ space: 6 }) {
            Text(card.title).fontSize(18).fontWeight(FontWeight.Medium).fontColor('#F4F7FC');
            Text(card.subtitle).fontSize(13).fontColor('#9BB0CD');
            Text('来源  ·  ' + card.source).fontSize(12).fontColor('#6F89AA');
          }.alignItems(HorizontalAlign.Start).layoutWeight(1);
          Button('播放').fontColor('#FFFFFF').backgroundColor('#2F7CF6').borderRadius(8)
            .onClick(() => this.play(card));
        }.width('100%').padding(15).backgroundColor('#17263D').borderRadius(14);
      }, (card: MediaCard) => card.title);

      if (this.cards.length === 0) {
        Text('没有匹配内容，请更换关键词或检查媒体源。')
          .width('100%').textAlign(TextAlign.Center).fontColor('#91A6C3').padding(30);
      }
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  @Builder
  private sourcePanel() {
    Column({ space: 14 }) {
      Column({ space: 4 }) {
        Text('媒体源').fontSize(27).fontWeight(FontWeight.Bold).fontColor('#F5F8FF');
        Text('管理源地址，检查后加载可播放内容').fontSize(13).fontColor('#8FA6C5');
      }.width('100%').alignItems(HorizontalAlign.Start);

      Column({ space: 8 }) {
        TextInput({ placeholder: '源名称', text: this.sourceName })
          .height(44).fontColor('#EAF2FF').backgroundColor('#1A2A43')
          .onChange((value: string) => { this.sourceName = value; });
        TextInput({ placeholder: 'HTTPS 源地址', text: this.sourceUrl })
          .height(44).fontColor('#EAF2FF').backgroundColor('#1A2A43')
          .onChange((value: string) => { this.sourceUrl = value; });
        Button('添加媒体源').width('100%').height(44).fontColor('#FFFFFF').backgroundColor('#2F7CF6')
          .onClick(() => this.addSource());
        Text(this.sourceMessage).fontSize(12).fontColor('#8FA6C5');
      }.width('100%').padding(15).backgroundColor('#17263D').borderRadius(14);

      ForEach(this.sources, (source: SourceConfig) => {
        Row({ space: 10 }) {
          Column({ space: 5 }) {
            Text(source.name).fontSize(17).fontWeight(FontWeight.Medium).fontColor('#F4F7FC');
            Text(source.url.length > 0 ? source.url : '未配置地址').fontSize(12).fontColor('#8FA6C5');
            Text(source.status).fontSize(12).fontColor(source.enabled ? '#52D39A' : '#E9B66F');
          }.alignItems(HorizontalAlign.Start).layoutWeight(1);
          Button(this.sourceChecking ? '加载中' : '检查')
            .fontColor('#D9E6F8').backgroundColor('#263D5C')
            .onClick(() => this.checkSource(source));
          Button(source.enabled ? '停用' : '启用')
            .fontColor('#D9E6F8').backgroundColor('#263D5C')
            .onClick(() => this.toggleSource(source));
          Button('删除').fontColor('#FFB4B4').backgroundColor('#402B3A')
            .onClick(() => this.removeSource(source));
        }.width('100%').padding(15).backgroundColor('#17263D').borderRadius(14);
      }, (source: SourceConfig) => source.name);

      if (this.sources.length === 0) {
        Text('暂无媒体源，请先添加 HTTPS 源。')
          .width('100%').textAlign(TextAlign.Center).fontColor('#91A6C3').padding(30);
      }
      if (this.sourceError.length > 0) {
        Row({ space: 8 }) {
          Text(this.sourceError).fontSize(12).fontColor('#FF9B9B').layoutWeight(1);
          Button('重试').fontColor('#FFFFFF').backgroundColor('#2F7CF6')
            .onClick(() => {
              const first: SourceConfig | undefined = this.sources.length > 0 ? this.sources[0] : undefined;
              if (first !== undefined) {
                this.checkSource(first);
              }
            });
        }.width('100%').padding(12).backgroundColor('#35213A').borderRadius(10);
      }
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  @Builder
  private historyPanel() {
    Column({ space: 14 }) {
      Row() {
        Column({ space: 4 }) {
          Text('播放历史').fontSize(27).fontWeight(FontWeight.Bold).fontColor('#F5F8FF');
          Text('最近播放的内容保存在当前设备').fontSize(13).fontColor('#8FA6C5');
        }.alignItems(HorizontalAlign.Start).layoutWeight(1);
        Button('清空').fontColor('#FFB4B4').backgroundColor('#402B3A')
          .onClick(() => {
            this.historyRepository.clear();
            this.history = this.historyRepository.list();
          });
      }.width('100%');

      ForEach(this.history, (item: HistoryItem) => {
        Row({ space: 12 }) {
          Column({ space: 4 }) {
            Text(item.title).fontSize(17).fontColor('#F4F7FC');
            Text(item.uri).fontSize(11).fontColor('#8FA6C5').maxLines(1);
          }.alignItems(HorizontalAlign.Start).layoutWeight(1);
          Button('继续').fontColor('#FFFFFF').backgroundColor('#2F7CF6')
            .onClick(() => { this.activeTab = 0; });
        }.width('100%').padding(15).backgroundColor('#17263D').borderRadius(14);
      }, (item: HistoryItem) => item.uri);

      if (this.history.length === 0) {
        Text('暂无播放记录').width('100%').textAlign(TextAlign.Center).fontColor('#91A6C3').padding(30);
      }
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  @Builder
  private settingsPanel() {
    Column({ space: 14 }) {
      Column({ space: 4 }) {
        Text('设置').fontSize(27).fontWeight(FontWeight.Bold).fontColor('#F5F8FF');
        Text('根据设备和网络情况调整体验').fontSize(13).fontColor('#8FA6C5');
      }.width('100%').alignItems(HorizontalAlign.Start);

      this.settingRow('流畅优先', '低带宽时优先选择较低码率轨道', this.smoothPlayback, (value: boolean) => {
        this.smoothPlayback = value;
      });
      this.settingRow('后台检查', '仅检查已启用媒体源，不运行第三方插件', this.backgroundCheck, (value: boolean) => {
        this.backgroundCheck = value;
      });

      Column({ space: 6 }) {
        Text('关于 TVBox').fontSize(16).fontColor('#F4F7FC');
        Text('HarmonyOS 原生迁移版 0.2.0').fontSize(13).fontColor('#8FA6C5');
        Text('播放器、持久化和签名能力将在 DevEco 验证阶段接入。').fontSize(12).fontColor('#6F89AA');
      }.width('100%').padding(16).backgroundColor('#17263D').borderRadius(14);
    }.width('100%').alignItems(HorizontalAlign.Start);
  }

  @Builder
  private settingRow(title: string, subtitle: string, enabled: boolean, changed: (value: boolean) => void) {
    Row({ space: 10 }) {
      Column({ space: 4 }) {
        Text(title).fontSize(17).fontColor('#F4F7FC');
        Text(subtitle).fontSize(12).fontColor('#8FA6C5');
      }.alignItems(HorizontalAlign.Start).layoutWeight(1);
      Toggle({ type: ToggleType.Switch, isOn: enabled }).onChange((value: boolean) => changed(value));
    }.width('100%').padding(16).backgroundColor('#17263D').borderRadius(14);
  }

  build() {
    Column() {
      this.header();
      this.tabBar();
      Scroll() {
        Column() {
          if (this.activeTab === 0) {
            this.homePanel();
          } else if (this.activeTab === 1) {
            this.sourcePanel();
          } else if (this.activeTab === 2) {
            this.historyPanel();
          } else {
            this.settingsPanel();
          }
        }.width('100%').padding({ left: 20, right: 20, top: 20, bottom: 28 });
      }.layoutWeight(1).backgroundColor('#0B1424');
    }.width('100%').height('100%').backgroundColor('#0B1424');
  }
}