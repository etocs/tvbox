import { SourceItem, SourceRepository } from '../model/SourceModel';

@Component
export default struct Home {
  private repository: SourceRepository = new SourceRepository();
  @State private keyword: string = '';
  @State private nameInput: string = '';
  @State private urlInput: string = '';
  @State private sources: Array<SourceItem> = this.repository.list();

  private refresh(): void {
    this.sources = this.repository.list();
  }

  build() {
    Column({ space: 12 }) {
      Row() {
        Text('TVBox').fontSize(28).fontWeight(FontWeight.Bold)
        Blank()
        Text('鸿蒙原生').fontSize(14).fontColor('#6B7280')
      }.width('100%')

      TextInput({ placeholder: '搜索源名称', text: this.keyword })
        .onChange((value: string) => { this.keyword = value; })
        .width('100%')

      Row({ space: 8 }) {
        TextInput({ placeholder: '源名称', text: this.nameInput })
          .onChange((value: string) => { this.nameInput = value; })
          .layoutWeight(1)
        TextInput({ placeholder: '源地址', text: this.urlInput })
          .onChange((value: string) => { this.urlInput = value; })
          .layoutWeight(2)
        Button('添加').onClick(() => {
          this.repository.add(this.nameInput, this.urlInput);
          this.nameInput = '';
          this.urlInput = '';
          this.refresh();
        })
      }.width('100%')

      List() {
        ForEach(this.sources.filter((item: SourceItem) => {
          return this.keyword.length === 0 || item.name.includes(this.keyword);
        }), (item: SourceItem) => {
          ListItem() {
            Row({ space: 10 }) {
              Column({ space: 4 }) {
                Text(item.name).fontSize(18)
                Text(item.url).fontSize(12).fontColor('#6B7280')
              }.layoutWeight(1)
              Button(item.enabled ? '已启用' : '已停用').onClick(() => {
                this.repository.toggle(item.id);
                this.refresh();
              })
              Button('删除').onClick(() => {
                this.repository.remove(item.id);
                this.refresh();
              })
            }.width('100%').padding({ top: 12, bottom: 12 })
          }
        }, (item: SourceItem) => item.id)
      }.layoutWeight(1).width('100%')

      Button('播放入口（待接入 AVPlayer）')
        .width('100%')
        .onClick(() => {
          console.info('Playback integration is the next migration stage.');
        })
    }.width('100%').height('100%').padding(20).backgroundColor('#F7F8FA')
  }
}