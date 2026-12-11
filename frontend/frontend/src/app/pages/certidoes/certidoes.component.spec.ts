import { ComponentFixture, TestBed } from '@angular/core/testing';

import { CertidoesComponent } from './certidoes.component';

describe('CertidoesComponent', () => {
  let component: CertidoesComponent;
  let fixture: ComponentFixture<CertidoesComponent>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [CertidoesComponent]
    })
    .compileComponents();

    fixture = TestBed.createComponent(CertidoesComponent);
    component = fixture.componentInstance;
    fixture.detectChanges();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
