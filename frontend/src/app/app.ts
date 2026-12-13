import { ChangeDetectionStrategy, Component } from '@angular/core';
import { MissionShellComponent } from './layout/mission-shell/mission-shell.component';

@Component({
  selector: 'app-root',
  imports: [MissionShellComponent],
  templateUrl: './app.html',
  styleUrl: './app.scss',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App {}
