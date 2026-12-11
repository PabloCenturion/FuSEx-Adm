import { ComponentFixture, TestBed } from '@angular/core/testing';

import { RessarcimentoComponent } from './ressarcimento.component';

describe('RessarcimentoComponent', () => {
  let component: RessarcimentoComponent;
  let fixture: ComponentFixture<RessarcimentoComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [RessarcimentoComponent]
    })
    .compileComponents();

    fixture = TestBed.createComponent(RessarcimentoComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
